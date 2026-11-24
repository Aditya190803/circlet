package app.circlet.ui.day

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import app.circlet.core.Confidence
import app.circlet.core.DaySummary
import app.circlet.core.LinkState
import app.circlet.core.StrapState
import app.circlet.core.SyncOutcome
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.SmallButton
import app.circlet.ui.design.label
import app.circlet.ui.design.agoWords
import app.circlet.ui.design.decimal
import app.circlet.ui.design.syncProgressLabel
import app.circlet.ui.state.DayUiState
import java.time.Instant
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
internal fun HomeSyncStatus(strap: StrapState, refreshing: Boolean, onRefresh: () -> Unit) {
    if (strap.link == LinkState.UNPAIRED) return
    val lastSync = strap.lastSync
    val sync = strap.sync
    val now by produceState(Instant.now(), lastSync) {
        while (lastSync != null) {
            value = Instant.now()
            delay(30_000)
        }
    }
    val last = lastSync?.let { "Last successful sync ${agoWords(it, now)}" } ?: "No successful sync yet"
    val failure = when (sync.lastOutcome) {
        SyncOutcome.STALLED -> "Sync stalled"
        SyncOutcome.DISCONNECTED -> "Sync interrupted"
        SyncOutcome.ACK_FAILED, SyncOutcome.DECODE_FAILED -> "Sync failed"
        else -> null
    }
    val status = when {
        sync.draining -> syncProgressLabel(sync)
        refreshing -> "Starting sync…"
        strap.link == LinkState.CONNECTING || strap.link == LinkState.RECONNECTING -> "Connecting to WHOOP"
        strap.link != LinkState.CONNECTED -> "WHOOP disconnected"
        failure != null -> failure
        else -> "WHOOP connected"
    }
    val retry = failure != null && strap.link == LinkState.CONNECTED && !sync.draining && !refreshing
    Card {
        ListRow(status, subtitle = last, trailing = if (retry) ({ SmallButton("Retry sync", onClick = onRefresh) }) else null)
    }
}

@Composable
internal fun HomeScoreContext(state: DayUiState, day: DaySummary, onOpen: (DayScreen) -> Unit) {
    val yesterday = state.earlier.lastOrNull { it.date == day.date.minusDays(1) }
    val recovery = day.recovery.score.value?.toDouble()
    val strain = day.strain.score.value
    if (recovery == null && strain == null && !state.recoveryCalibrating) return

    val driver = day.recovery.drivers.filter { it.contribution != null }
        .maxByOrNull { abs(requireNotNull(it.contribution)) }
    val strongest = driver?.contribution?.takeIf { abs(it) >= 0.05 }?.let {
        "${driver.kind.label()} ${if (it > 0) "+" else "−"}${abs(it).decimal()} pts"
    }
    val activity = day.activities.filter { it.strain.value != null }.maxByOrNull { requireNotNull(it.strain.value) }
    val zones = day.strain.zoneMinutes.minutes
    val highestZone = zones.indexOfLast { it > 0 }.takeIf { it > 0 }

    Card("What changed") {
        if (recovery != null || state.recoveryCalibrating) {
            val note = if (state.recoveryCalibrating) {
                "Calibrating · ${state.baselineNights} of ${state.baselineNights + state.baselineNightsLeft} nights"
            } else strongest?.let { "Largest score contribution · $it" }
            ListRow(
                "Recovery",
                subtitle = listOfNotNull(changeToday(recovery, yesterday?.recovery?.score?.value?.toDouble()), note)
                    .joinToString("\n").ifEmpty { null },
                onClick = { onOpen(DayScreen.RECOVERY) },
            )
        }
        if (strain != null) {
            if (recovery != null || state.recoveryCalibrating) Divider()
            val contributor = when {
                activity != null -> "Highest-strain activity · ${activity.sport.label()} ${activity.strain.value?.decimal()}"
                highestZone != null -> "${zones[highestZone]} min in zone $highestZone"
                else -> null
            }
            val note = listOfNotNull(
                contributor,
                "Low-confidence estimate".takeIf { day.strain.score.confidence == Confidence.LOW },
            )
            ListRow(
                "Strain",
                subtitle = (listOfNotNull(changeToday(strain, yesterday?.strain?.score?.value)) + note)
                    .joinToString("\n").ifEmpty { null },
                onClick = { onOpen(DayScreen.STRAIN) },
            )
        }
    }
}

private fun changeToday(score: Double?, yesterday: Double?): String? {
    if (score == null || yesterday == null) return null
    val difference = score - yesterday
    return if (abs(difference) < 0.05) "Same as yesterday"
    else "${if (difference > 0) "+" else "−"}${abs(difference).decimal()} vs yesterday"
}

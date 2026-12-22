package app.circlet.ui.day

import androidx.compose.runtime.Composable
import app.circlet.core.Confidence
import app.circlet.core.DaySummary
import app.circlet.core.LinkState
import app.circlet.core.StrapState
import app.circlet.core.SyncOutcome
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.label
import app.circlet.ui.design.agoWords
import app.circlet.ui.design.decimal
import app.circlet.ui.design.syncProgressLabel
import app.circlet.ui.state.DayUiState
import kotlin.math.abs
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus

/** What the sync icon in Home's top bar shows. */
enum class SyncMark { SYNCING, FAILED }

/** Syncing while a drain, a requested sync or a reconnect is under way; failed when the last drain broke off. Otherwise nothing. */
fun syncMark(strap: StrapState, refreshing: Boolean): SyncMark? {
    if (strap.link == LinkState.UNPAIRED) return null
    val sync = strap.sync
    return when {
        sync.draining || refreshing -> SyncMark.SYNCING
        strap.link == LinkState.CONNECTING || strap.link == LinkState.RECONNECTING -> SyncMark.SYNCING
        sync.lastOutcome in setOf(SyncOutcome.STALLED, SyncOutcome.DISCONNECTED, SyncOutcome.ACK_FAILED, SyncOutcome.DECODE_FAILED) ->
            SyncMark.FAILED
        else -> null
    }
}

/** The icon's spoken description, with the last good sync. */
fun syncDescription(mark: SyncMark, strap: StrapState, now: Instant): String {
    val state = if (mark == SyncMark.SYNCING) syncProgressLabel(strap.sync).takeIf { strap.sync.draining } ?: "Syncing" else "Sync failed, tap to retry"
    val last = strap.lastSync?.let { "last successful sync ${agoWords(it, now)}" } ?: "no successful sync yet"
    return "$state, $last"
}

@Composable
internal fun HomeScoreContext(state: DayUiState, day: DaySummary, onOpen: (DayScreen) -> Unit) {
    val yesterday = state.earlier.lastOrNull { it.date == day.date.minus(1, DateTimeUnit.DAY) }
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
                subtitle = listOfNotNull(changeSince(recovery, yesterday?.recovery?.score?.value?.toDouble(), state.isToday), note)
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
                subtitle = (listOfNotNull(changeSince(strain, yesterday?.strain?.score?.value, state.isToday)) + note)
                    .joinToString("\n").ifEmpty { null },
                onClick = { onOpen(DayScreen.STRAIN) },
            )
        }
    }
}

private fun changeSince(score: Double?, yesterday: Double?, today: Boolean): String? {
    if (score == null || yesterday == null) return null
    val difference = score - yesterday
    val before = if (today) "yesterday" else "the day before"
    return if (abs(difference) < 0.05) "Same as $before"
    else "${if (difference > 0) "+" else "−"}${abs(difference).decimal()} vs $before"
}

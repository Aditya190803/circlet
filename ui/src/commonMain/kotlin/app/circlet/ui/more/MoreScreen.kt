package app.circlet.ui.more

import app.circlet.core.Activity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.CloudSyncState
import app.circlet.core.DoubleTapAction
import app.circlet.core.LinkState
import app.circlet.core.MassUnit
import app.circlet.core.Profile
import app.circlet.core.ScheduledAlarm
import app.circlet.core.StrapState
import app.circlet.core.ThemeStyle
import app.circlet.core.UserSettings
import app.circlet.core.ageOn
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.MenuGroup
import app.circlet.ui.design.MenuRows
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.agoWords
import app.circlet.ui.design.body
import app.circlet.ui.design.label
import app.circlet.ui.design.number
import app.circlet.ui.design.syncProgressLabel
import app.circlet.ui.design.title
import app.circlet.ui.state.StrapAction
import app.circlet.ui.strap.Access
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime

/** Everything the More tab can ask for. */
class MoreActions(
    val sync: () -> Unit = {},
    val buzz: () -> Unit = {},
    val find: () -> Unit = {},
    val rename: (String) -> Unit = {},
    val forget: () -> Unit = {},
    val setBroadcast: (Boolean) -> Unit = {},
    val setDoubleTap: (DoubleTapAction) -> Unit = {},
    val setFindPhone: (Boolean) -> Unit = {},
    val pair: () -> Unit = {},
    val profile: () -> Unit = {},
    val units: () -> Unit = {},
    val notifications: () -> Unit = {},
    val about: () -> Unit = {},
    val trends: () -> Unit = {},
    val journal: () -> Unit = {},
    val alarms: () -> Unit = {},
    val stress: () -> Unit = {},
    val workouts: () -> Unit = {},
    val data: () -> Unit = {},
    val importHistory: () -> Unit = {},
    val breathe: () -> Unit = {},
    val diagnostics: () -> Unit = {},
    val gallery: (() -> Unit)? = null,
    val device: () -> Unit = {},
    val updates: () -> Unit = {},
    val planner: () -> Unit = {},
    val coach: () -> Unit = {},
    val cycle: (() -> Unit)? = null,
    val zones: () -> Unit = {},
    val plan: () -> Unit = {},
    val detection: () -> Unit = {},
)

/** What the More tab shows beside its rows, so most answers need no tap. */
data class MoreFacts(
    val profile: Profile? = null,
    val nextAlarm: ScheduledAlarm? = null,
    val cloud: CloudSyncState = CloudSyncState(supported = false),
)

/** The strap first, then what is opened every day, then settings and data, each row with its current value on the right. */
@Composable
fun MoreScreen(
    strap: StrapState,
    settings: UserSettings,
    access: Access,
    busy: StrapAction?,
    actions: MoreActions,
    facts: MoreFacts = MoreFacts(),
    updateLine: String? = null,
) {
    val format = LocalTimeFormat.current
    val now = Clock.System.now()
    val paired = strap.link != LinkState.UNPAIRED
    Column(Modifier.fillMaxSize()) {
        ScreenColumn {
            Spacer(Modifier.height(4.dp))
            StrapSummary(strap, access, busy, actions)
            val profile: @Composable () -> Unit = {
                ListRow("Profile", Glyph.Person, facts.profile?.let { profileLine(it, settings.mass, now.toLocalDateTime(format.zone).date) } ?: "Add your date of birth, height and weight", onClick = actions.profile)
            }
            // Every score leans on these details, so the row leads until they are filled in.
            val unfinished = facts.profile?.missing()?.isNotEmpty() == true
            if (unfinished) MenuGroup(null) { profile() }
            MenuGroup("Every day") {
                MenuRows(
                    { ListRow("Journal", Glyph.Journal, onClick = actions.journal) },
                    { ListRow("Activities", Glyph.Run, onClick = actions.workouts) },
                    { ListRow("Alarms", Glyph.Alarm, value = facts.nextAlarm?.let { format.time(it.at) } ?: "None set", onClick = actions.alarms) },
                    { ListRow("Sleep planner", Glyph.Moon, value = settings.plannerWakeMinute?.let { "Up at ${clockLabel(it, format.twentyFourHour)}" }, onClick = actions.planner) },
                    actions.cycle?.let { open -> { ListRow("Cycle", Glyph.Calendar, onClick = open) } },
                )
            }
            MenuGroup("Explore") {
                MenuRows(
                    { ListRow("My plan", Glyph.Target, onClick = actions.plan) },
                    { ListRow("Ask about your data", Glyph.Bulb, onClick = actions.coach) },
                    { ListRow("Stress", Glyph.Stress, onClick = actions.stress) },
                    { ListRow("Breathe", Glyph.Breathing, onClick = actions.breathe) },
                )
            }
            MenuGroup("Settings") {
                MenuRows(
                    if (unfinished) null else profile,
                    { ListRow("Notifications", Glyph.Bell, onClick = actions.notifications) },
                    { ListRow("Display and units", Glyph.Ruler, value = settings.theme.shortName(), onClick = actions.units) },
                    { ListRow("Heart rate zones", Glyph.Heart, onClick = actions.zones) },
                    { ListRow("Activity detection", Glyph.Run, value = if (settings.detectMinutes == 0) "Off" else "${settings.detectMinutes} min+", onClick = actions.detection) },
                )
            }
            MenuGroup("Your data") {
                MenuRows(
                    {
                        val problem = facts.cloud.signedIn && facts.cloud.message != null
                        ListRow(
                            "Backup and data", Glyph.Export, value = cloudLine(facts.cloud, now),
                            valueColor = if (problem) Palette.Warn else Palette.Dim, onClick = actions.data,
                        )
                    },
                    { ListRow("Import WHOOP history", Glyph.Import, onClick = actions.importHistory) },
                )
            }
            MenuGroup("Support") {
                MenuRows(
                    updateLine?.let { line -> { ListRow("App updates", Glyph.Sync, line, onClick = actions.updates) } },
                    if (paired) ({ ListRow("Sync diagnostics", Glyph.Document, onClick = actions.diagnostics) }) else null,
                    { ListRow("About and licences", Glyph.Info, onClick = actions.about) },
                    actions.gallery?.let { open -> { ListRow("Screen gallery", Glyph.Grid, "Debug builds only", onClick = open) } },
                )
            }
        }
    }
}

/** The strap at a glance. The card opens its settings; the button does the one thing most often wanted. */
@Composable
private fun StrapSummary(strap: StrapState, access: Access, busy: StrapAction?, actions: MoreActions) {
    if (strap.link == LinkState.UNPAIRED) {
        Card(onClick = actions.device) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Glyph.Strap, Palette.White, 26.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("No strap paired", style = title(17.sp))
                    Text("Pair one to start recording.", style = body(13.sp, Palette.Faint))
                }
            }
            Spacer(Modifier.height(14.dp))
            PrimaryButton("Pair a strap", onClick = actions.pair)
        }
        return
    }
    val syncing = strap.sync.draining || busy == StrapAction.SYNC
    Card(onClick = actions.device) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Glyph.Strap, if (strap.link == LinkState.CONNECTED) Palette.Teal else Palette.Faint, 26.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(strap.name ?: "Strap", style = title(17.sp))
                Text(strapLine(strap, Clock.System.now()), style = body(13.sp, Palette.Faint))
            }
            strap.batteryPercent?.let {
                Text("${it.roundToInt()}", style = number(22.sp))
                Text("%", style = label(12.sp, Palette.Dim), modifier = Modifier.padding(start = 2.dp, end = 8.dp))
            }
            Icon(Glyph.ChevronRight, Palette.Faint, 16.dp)
        }
        if (!access.ready) {
            Spacer(Modifier.height(12.dp))
            Text("Background sync needs a permission. Tap to fix it.", style = body(13.sp, Palette.Warn))
        }
        Spacer(Modifier.height(14.dp))
        SecondaryButton(
            when {
                strap.sync.draining -> syncProgressLabel(strap.sync)
                syncing -> "Syncing"
                else -> "Sync now"
            },
            enabled = !syncing && busy == null && strap.link != LinkState.CONNECTING,
            glyph = Glyph.Sync,
            onClick = actions.sync,
        )
    }
}

internal val Access.ready: Boolean get() = nearby && notifications && battery

internal fun strapLine(strap: StrapState, now: Instant): String {
    val state = when (strap.link) {
        LinkState.CONNECTED -> if (strap.onWrist == false) "Off wrist" else "Connected"
        LinkState.CONNECTING, LinkState.RECONNECTING -> "Searching"
        else -> "Offline"
    }
    return listOfNotNull(state, "charging".takeIf { strap.charging == true }, strap.lastSync?.let { "synced ${agoWords(it, now)}" }).joinToString(" · ")
}

internal fun profileLine(profile: Profile, unit: MassUnit, today: LocalDate): String? = listOfNotNull(
    profile.ageOn(today)?.let { "$it years" },
    profile.heightCm?.let { heightWords(it.roundToInt().toDouble(), unit) },
    profile.weightKg?.let { if (unit == MassUnit.POUND) "${(it * POUNDS_PER_KILOGRAM).roundToInt()} lb" else "${it.roundToInt()} kg" },
).joinToString(" · ").ifEmpty { null }

internal fun cloudLine(cloud: CloudSyncState, now: Instant): String? = when {
    !cloud.supported -> null
    !cloud.signedIn -> "Not backed up"
    cloud.message != null -> "Needs attention"
    else -> cloud.lastUpload?.let { "Backed up ${agoWords(it, now)}" } ?: "Signed in"
}

private fun ThemeStyle.shortName() = when (this) {
    ThemeStyle.MATCH_SYSTEM -> "Match phone"
    ThemeStyle.LIGHT -> "Light"
    ThemeStyle.DARK -> "Dark"
}

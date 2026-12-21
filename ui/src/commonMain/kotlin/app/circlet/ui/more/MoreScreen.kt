package app.circlet.ui.more

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.circlet.core.DoubleTapAction
import app.circlet.core.LinkState
import app.circlet.core.OnboardingChecks
import app.circlet.core.StrapState
import app.circlet.core.UserSettings
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.MenuItem
import app.circlet.ui.design.MenuSection
import app.circlet.ui.state.StrapAction
import app.circlet.ui.strap.Access
import kotlin.math.roundToInt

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
)

@Composable
fun MoreScreen(
    strap: StrapState,
    settings: UserSettings,
    checks: OnboardingChecks,
    access: Access,
    busy: StrapAction?,
    actions: MoreActions,
    updateLine: String? = null,
) {
    Column(Modifier.fillMaxSize()) {
        ScreenColumn {
            MenuSection("Your strap")
            MenuItem("Device settings", Glyph.Strap, deviceSummary(strap, access), onClick = actions.device)
            MenuSection("Your day")
            MenuItem("Journal", Glyph.Journal, "Log how the day went and see what moves your scores", onClick = actions.journal)
            MenuItem("Alarms", Glyph.Alarm, "Wake-up alarms the strap can buzz for", onClick = actions.alarms)
            MenuItem("Stress", Glyph.Stress, "Stress through the selected day", onClick = actions.stress)
            MenuItem("Workouts", Glyph.Run, "Activities for the selected day", onClick = actions.workouts)
            MenuItem("Breathe", Glyph.Breathing, "Paced breathing with your heart rate", onClick = actions.breathe)
            MenuSection("Account & settings")
            MenuItem("Profile", Glyph.Person, "Age, height, weight, max heart rate and lean mass", onClick = actions.profile)
            MenuItem("Units", Glyph.Ruler, "Weight and clock", onClick = actions.units)
            MenuItem("Notifications", Glyph.Bell, "Call buzz, off-wrist and low-battery alerts, quiet hours", onClick = actions.notifications)
            MenuSection("Data")
            MenuItem("Cloud and data", Glyph.Export, "Firebase sync, Health Connect, export and restore", onClick = actions.data)
            MenuItem("Import WHOOP history", Glyph.Import, "Bring in your earlier days and baseline", onClick = actions.importHistory)
            MenuSection("Support")
            MenuItem("Sync diagnostics", Glyph.Settings, "How recent syncs ended, with a log you can save", onClick = actions.diagnostics)
            if (updateLine != null) MenuItem("App updates", Glyph.Sync, updateLine, onClick = actions.updates)
            MenuItem("About and licences", Glyph.Info, "How scores are made, and the open-source notices", onClick = actions.about)
            actions.gallery?.let { open ->
                MenuItem("Screen gallery", Glyph.Grid, "Debug builds only. Every component and screen state.", onClick = open)
            }
        }
    }
}

/** The line under Device settings: the strap's state, or what needs doing. */
internal fun deviceSummary(strap: StrapState, access: Access): String {
    if (strap.link == LinkState.UNPAIRED) return "No strap paired. Tap to pair one."
    val battery = strap.batteryPercent?.roundToInt()?.let { "$it%" }
    val state = when (strap.link) {
        LinkState.CONNECTED -> "Connected"
        LinkState.CONNECTING, LinkState.RECONNECTING -> "Searching"
        else -> "Offline"
    }
    val warning = if (access.nearby && access.notifications && access.battery) null else "background sync needs attention"
    return listOfNotNull(strap.name ?: "Strap", state, battery, warning).joinToString(" · ")
}

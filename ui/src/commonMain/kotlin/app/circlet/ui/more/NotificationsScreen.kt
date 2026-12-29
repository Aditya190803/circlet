package app.circlet.ui.more

import kotlinx.datetime.LocalTime
import app.circlet.ui.design.TimeWheel
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.PrimaryButton
import app.circlet.core.Reminder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.circlet.core.UserSettings
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Divider
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.MenuGroup
import app.circlet.ui.design.ToggleRow
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Segmented
import app.circlet.ui.design.format

private val THRESHOLDS = listOf(10, 15, 20, 30)
private const val DEFAULT_QUIET_START = 22 * 60
private const val DEFAULT_QUIET_END = 7 * 60

/** [paired] hides what only a strap can do until there is one. */
@Composable
fun NotificationsScreen(settings: UserSettings, onChange: (UserSettings) -> Unit, onBack: () -> Unit, reminders: Boolean = true, paired: Boolean = true) {
    val start = settings.quietStartMinute
    val end = settings.quietEndMinute
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Notifications", onBack = onBack)
        ScreenColumn {
            if (reminders) {
                ReminderGroup("Your day", listOf(Reminder.MORNING, Reminder.BEDTIME, Reminder.WEEKLY_RECAP), settings, onChange)
            }
            if (paired) {
                MenuGroup("Strap") {
                    ToggleRow("Off wrist", settings.offWristAlerts, "After 5 minutes off your wrist") { onChange(settings.copy(offWristAlerts = it)) }
                    Divider()
                    ToggleRow("Low battery", settings.lowBatteryAlerts, "Once, when it drops to the level you pick") { onChange(settings.copy(lowBatteryAlerts = it)) }
                    if (settings.lowBatteryAlerts) {
                        Segmented(THRESHOLDS.map { "$it%" }, THRESHOLDS.indexOf(settings.lowBatteryThreshold)) { onChange(settings.copy(lowBatteryThreshold = THRESHOLDS[it])) }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
            MenuGroup("Journal") {
                ToggleRow("Ask about yesterday", settings.askYesterday, "The first time you open Circlet each day, if it isn't logged") {
                    onChange(settings.copy(askYesterday = it))
                }
                if (reminders) {
                    Divider()
                    ReminderToggle(Reminder.JOURNAL, settings, onChange)
                }
            }
            if (reminders) {
                ReminderGroup("Movement", listOf(Reminder.MOVE, Reminder.STEP_GOAL, Reminder.STRAIN_TARGET), settings, onChange)
            }
            if (paired) CallBuzzCard(settings, onChange)
            MenuGroup(null) {
                ToggleRow("Quiet hours", start != null && end != null, "No alerts or reminders in this window") {
                    onChange(
                        if (it) settings.copy(quietStartMinute = DEFAULT_QUIET_START, quietEndMinute = DEFAULT_QUIET_END)
                        else settings.copy(quietStartMinute = null, quietEndMinute = null),
                    )
                }
                if (start != null && end != null) {
                    Divider()
                    QuietTime("From", start) { onChange(settings.copy(quietStartMinute = it)) }
                    Divider()
                    QuietTime("Until", end) { onChange(settings.copy(quietEndMinute = it)) }
                }
            }
        }
    }
}

private fun Reminder.words(): Pair<String, String> = when (this) {
    Reminder.MORNING -> "Morning summary" to "Sleep and recovery, once your night is scored"
    Reminder.BEDTIME -> "Bedtime" to "Half an hour before your planned or recommended bedtime"
    Reminder.MOVE -> "Time to move" to "After 90 minutes in the day with almost no steps"
    Reminder.STRAIN_TARGET -> "Strain target reached" to "When today's strain meets the target your recovery sets"
    Reminder.STEP_GOAL -> "Step goal reached" to "When you reach your daily steps"
    Reminder.JOURNAL -> "Evening reminder" to "In the evening, if the day has no entry"
    Reminder.WEEKLY_RECAP -> "Weekly recap" to "Monday morning, about the week before"
}

@Composable
private fun ReminderGroup(title: String, shown: List<Reminder>, settings: UserSettings, onChange: (UserSettings) -> Unit) {
    MenuGroup(title) {
        shown.forEachIndexed { index, reminder ->
            if (index > 0) Divider()
            ReminderToggle(reminder, settings, onChange)
        }
    }
}

@Composable
private fun ReminderToggle(reminder: Reminder, settings: UserSettings, onChange: (UserSettings) -> Unit) {
    val (name, detail) = reminder.words()
    ToggleRow(name, reminder in settings.reminders, detail) { on ->
        onChange(settings.copy(reminders = if (on) settings.reminders + reminder else settings.reminders - reminder))
    }
}

@Composable
private fun QuietTime(title: String, minute: Int, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ListRow(title, value = clockLabel(minute, LocalTimeFormat.current.twentyFourHour), valueColor = Palette.White, onClick = { open = true })
    if (open) {
        var picked by remember { mutableIntStateOf(minute) }
        Sheet("Quiet hours: ${title.lowercase()}", onDismiss = { open = false }) {
            TimeWheel(LocalTime(minute / 60, minute % 60)) { picked = it.hour * 60 + it.minute }
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Set time") {
                onChange(picked)
                open = false
            }
        }
    }
}

internal fun clockLabel(minuteOfDay: Int, twentyFourHour: Boolean): String {
    val hour = minuteOfDay / 60
    val minute = minuteOfDay % 60
    if (twentyFourHour) return "%02d:%02d".format(hour, minute)
    val twelve = if (hour % 12 == 0) 12 else hour % 12
    return "%d:%02d %s".format(twelve, minute, if (hour < 12) "AM" else "PM")
}

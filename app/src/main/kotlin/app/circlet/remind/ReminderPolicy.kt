package app.circlet.remind

import app.circlet.core.Reminder
import app.circlet.core.UserSettings
import app.circlet.core.WeeklyRecap
import app.circlet.ui.OpenRequest
import app.circlet.ui.design.decimal
import app.circlet.ui.design.grouped
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.minutesWords
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDateTime

private const val MORNING_FROM = 4 * 60
private const val MORNING_UNTIL = 12 * 60
private const val JOURNAL_FROM = 20 * 60 + 30
private const val RECAP_FROM = 8 * 60
private const val MOVE_FROM = 9 * 60 + 30
private const val MOVE_UNTIL = 20 * 60
private val BEDTIME_LEAD = 30.minutes

/** Fewer steps than this over the last hour and a half is sitting still. */
private const val STILL_STEPS = 120

/** What the reminders look at. A null is something not known, and never sets one off. */
data class ReminderFacts(
    val now: Instant,
    val clock: LocalDateTime,
    val sleepPercent: Int? = null,
    val asleepMinutes: Int? = null,
    val recovery: Int? = null,
    val strain: Double? = null,
    val targetStrain: Double? = null,
    val steps: Int? = null,
    /** Steps over the last three finished half hours, null when one of them has no reading. */
    val recentSteps: Int? = null,
    val bedtime: Instant? = null,
    val journaled: Boolean = true,
    val training: Boolean = false,
    val lastWeek: WeeklyRecap? = null,
)

/** A notification to post: what it says, and the screen a tap opens. */
data class ReminderNote(val reminder: Reminder, val title: String, val text: String, val opens: OpenRequest)

/** The reminders due now. [sentToday] are the ones already given today, and [movedRecently] is true for a while after a move reminder. */
fun dueReminders(facts: ReminderFacts, settings: UserSettings, sentToday: Set<Reminder>, movedRecently: Boolean): List<ReminderNote> {
    val minute = facts.clock.hour * 60 + facts.clock.minute
    if (inQuietHours(minute, settings.quietStartMinute, settings.quietEndMinute)) return emptyList()
    return Reminder.entries.filter { it in settings.reminders && it !in sentToday }.mapNotNull { reminder ->
        when (reminder) {
            Reminder.MORNING -> morning(facts, minute)
            Reminder.BEDTIME -> bedtime(facts)
            Reminder.MOVE -> if (movedRecently) null else move(facts, minute)
            Reminder.STRAIN_TARGET -> strain(facts)
            Reminder.STEP_GOAL -> settings.stepGoal?.let { stepGoal(facts, it) }
            Reminder.JOURNAL -> if (facts.journaled || minute < JOURNAL_FROM) null
            else ReminderNote(reminder, "How was today?", "Log what shaped it, so Circlet can show what moves your recovery.", OpenRequest.JOURNAL)
            Reminder.WEEKLY_RECAP -> recap(facts, minute)
        }
    }
}

/** True inside a window that may run over midnight. Both ends null means there is none. */
internal fun inQuietHours(minute: Int, start: Int?, end: Int?): Boolean = when {
    start == null || end == null || start == end -> false
    start < end -> minute in start until end
    else -> minute >= start || minute < end
}

private fun morning(facts: ReminderFacts, minute: Int): ReminderNote? {
    val recovery = facts.recovery ?: return null
    if (minute !in MORNING_FROM until MORNING_UNTIL || facts.asleepMinutes == null) return null
    val target = facts.targetStrain?.let { " Aim for ${it.decimal()} strain today." }.orEmpty()
    val sleep = "Slept ${hoursMinutes(facts.asleepMinutes)}" + facts.sleepPercent?.let { ", $it% of what you needed" }.orEmpty()
    return ReminderNote(Reminder.MORNING, "Recovery is $recovery%", "$sleep.$target", OpenRequest.HOME)
}

private fun bedtime(facts: ReminderFacts): ReminderNote? {
    val left = (facts.bedtime ?: return null) - facts.now
    if (left > BEDTIME_LEAD || left.isNegative()) return null
    return ReminderNote(Reminder.BEDTIME, "Bedtime in ${minutesWords(left.inWholeMinutes)}", "Start winding down to get the sleep you need.", OpenRequest.PLANNER)
}

private fun move(facts: ReminderFacts, minute: Int): ReminderNote? {
    val recent = facts.recentSteps ?: return null
    if (minute !in MOVE_FROM until MOVE_UNTIL || recent >= STILL_STEPS || facts.training) return null
    return ReminderNote(Reminder.MOVE, "Time to move", "You have barely moved for an hour and a half. A few minutes on your feet helps.", OpenRequest.STEPS)
}

private fun strain(facts: ReminderFacts): ReminderNote? {
    val strain = facts.strain ?: return null
    val target = facts.targetStrain ?: return null
    if (strain < target) return null
    return ReminderNote(Reminder.STRAIN_TARGET, "Strain target reached", "You are at ${strain.decimal()} against a target of ${target.decimal()}.", OpenRequest.STRAIN)
}

private fun stepGoal(facts: ReminderFacts, goal: Int): ReminderNote? {
    val steps = facts.steps ?: return null
    if (steps < goal) return null
    return ReminderNote(Reminder.STEP_GOAL, "Step goal reached", "${steps.grouped()} steps, past your goal of ${goal.grouped()}.", OpenRequest.STEPS)
}

private fun recap(facts: ReminderFacts, minute: Int): ReminderNote? {
    if (facts.clock.dayOfWeek != DayOfWeek.MONDAY || minute < RECAP_FROM) return null
    val week = facts.lastWeek ?: return null
    val parts = listOfNotNull(
        week.averageRecovery.value?.let { "recovery ${it.decimal(0)}%" },
        week.averageSleepPerformance.value?.let { "sleep ${it.decimal(0)}%" },
        week.averageStrain.value?.let { "strain ${it.decimal()}" },
    )
    if (parts.isEmpty()) return null
    return ReminderNote(Reminder.WEEKLY_RECAP, "Your week in review", "Averages: ${parts.joinToString(", ")}.", OpenRequest.RECAP)
}

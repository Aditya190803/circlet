package app.circlet.remind

import app.circlet.core.ClockStyle
import app.circlet.core.DoubleTapAction
import app.circlet.core.MassUnit
import app.circlet.core.Reminder
import app.circlet.core.UserSettings
import kotlin.time.Duration.Companion.minutes
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderPolicyTest {
    private val everything = UserSettings(
        MassUnit.KILOGRAM, ClockStyle.H24, DoubleTapAction.STOP_ALARM, heartRateBroadcast = false,
        reminders = Reminder.entries.toSet(), stepGoal = 8_000,
    )

    private fun facts(hour: Int, minute: Int = 0) = LocalDateTime(2026, 12, 22, hour, minute).let { ReminderFacts(it.toInstant(TimeZone.UTC), it) }

    private fun due(facts: ReminderFacts, settings: UserSettings = everything, sent: Set<Reminder> = emptySet(), moved: Boolean = false) =
        dueReminders(facts, settings, sent, moved).map { it.reminder }

    @Test
    fun nothingKnownRemindsOfNothing() {
        for (hour in 0..23) assertTrue(due(facts(hour)).isEmpty())
    }

    @Test
    fun theMorningSummaryWaitsForTheNightAndComesOnce() {
        val scored = facts(7).copy(recovery = 61, asleepMinutes = 432, sleepPercent = 88)
        assertEquals(listOf(Reminder.MORNING), due(scored))
        assertTrue(due(scored, sent = setOf(Reminder.MORNING)).isEmpty())
        assertTrue(due(facts(15).copy(recovery = 61, asleepMinutes = 432)).isEmpty())
        assertEquals("Slept 7:12, 88% of what you needed.", dueReminders(scored, everything, emptySet(), false).single().text)
    }

    @Test
    fun bedtimeIsOnlyRemindedInTheHalfHourBefore() {
        val evening = facts(22)
        assertEquals(listOf(Reminder.BEDTIME), due(evening.copy(bedtime = evening.now + 25.minutes)))
        assertTrue(due(evening.copy(bedtime = evening.now + 45.minutes)).isEmpty())
        assertTrue(due(evening.copy(bedtime = evening.now - 5.minutes)).isEmpty())
    }

    @Test
    fun quietHoursHoldEverythingBackOverMidnight() {
        val quiet = everything.copy(quietStartMinute = 22 * 60, quietEndMinute = 7 * 60)
        assertTrue(due(facts(23).copy(steps = 9_000), quiet).isEmpty())
        assertEquals(listOf(Reminder.STEP_GOAL), due(facts(12).copy(steps = 9_000), quiet))
        assertTrue(inQuietHours(30, 22 * 60, 7 * 60))
        assertFalse(inQuietHours(7 * 60, 22 * 60, 7 * 60))
        assertFalse(inQuietHours(30, null, null))
    }

    @Test
    fun sittingStillIsNotRemindedWhileTrainingOrJustAfterAReminder() {
        val still = facts(14).copy(recentSteps = 20)
        assertEquals(listOf(Reminder.MOVE), due(still))
        assertTrue(due(still, moved = true).isEmpty())
        assertTrue(due(still.copy(training = true)).isEmpty())
        assertTrue(due(facts(23).copy(recentSteps = 20)).isEmpty())
    }

    @Test
    fun targetsAreRemindedWhenReached() {
        assertEquals(listOf(Reminder.STRAIN_TARGET), due(facts(18).copy(strain = 12.0, targetStrain = 11.5)))
        assertTrue(due(facts(18).copy(strain = 11.0, targetStrain = 11.5)).isEmpty())
        assertTrue(due(facts(18).copy(steps = 9_000), everything.copy(stepGoal = null)).isEmpty())
    }

    @Test
    fun aReminderSwitchedOffStaysQuiet() {
        assertTrue(due(facts(21).copy(journaled = false), everything.copy(reminders = emptySet())).isEmpty())
        assertEquals(listOf(Reminder.JOURNAL), due(facts(21).copy(journaled = false)))
    }
}

package app.circlet.strap

import app.circlet.core.SleepStage
import app.circlet.core.StrapAlarm
import app.circlet.strap.alarm.AlarmScheduler
import app.circlet.strap.alarm.AlarmTick
import app.circlet.strap.alarm.SmartWake
import app.circlet.strap.alarm.decideTick
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmScheduleTest {
    private val auckland = TimeZone.of("Pacific/Auckland")
    private val losAngeles = TimeZone.of("America/Los_Angeles")
    private val wake = LocalTime(7, 30)

    @Test
    fun nextFireSkipsDaysThatAreNotSelected() {
        val monday = onOrAfter(LocalDate(2026, 10, 1), DayOfWeek.MONDAY)
        val wednesday = onOrAfter(monday.plus(1, DateTimeUnit.DAY), DayOfWeek.WEDNESDAY)
        val alarm = alarm(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
        val before = monday.atTime(7, 0).toInstant(auckland)
        val first = AlarmScheduler.next(listOf(alarm), before, auckland)
        assertEquals(monday.atTime(wake).toInstant(auckland), first?.at)
        assertEquals(DayOfWeek.MONDAY, first!!.at.toLocalDateTime(auckland).dayOfWeek)

        val afterMonday = monday.atTime(8, 0).toInstant(auckland)
        val second = AlarmScheduler.next(listOf(alarm), afterMonday, auckland)
        assertEquals(wednesday.atTime(wake).toInstant(auckland), second?.at)
        assertEquals(DayOfWeek.WEDNESDAY, second!!.at.toLocalDateTime(auckland).dayOfWeek)
    }

    @Test
    fun theSameInstantIsADifferentLocalMorningAcrossZones() {
        val monday = onOrAfter(LocalDate(2026, 10, 1), DayOfWeek.MONDAY)
        val alarm = alarm(setOf(DayOfWeek.MONDAY))
        val after = monday.atTime(7, 0).toInstant(auckland)
        val inAuckland = alarm.nextFire(after, auckland)
        val inLosAngeles = alarm.nextFire(after, losAngeles)
        assertEquals(monday.atTime(wake).toInstant(auckland), inAuckland)
        assertEquals(monday.atTime(wake).toInstant(losAngeles), inLosAngeles)
        assertNotEquals(inAuckland, inLosAngeles)
        assertEquals(DayOfWeek.MONDAY, inAuckland!!.toLocalDateTime(auckland).dayOfWeek)
        assertEquals(DayOfWeek.MONDAY, inLosAngeles!!.toLocalDateTime(losAngeles).dayOfWeek)
    }

    @Test
    fun disabledAndEmptySchedulesDoNotFire() {
        val monday = onOrAfter(LocalDate(2026, 10, 1), DayOfWeek.MONDAY)
        val after = monday.atStartOfDayIn(auckland)
        assertNull(alarm(setOf(DayOfWeek.MONDAY)).copy(enabled = false).nextFire(after, auckland))
        assertNull(alarm(emptySet()).nextFire(after, auckland))
        assertNull(AlarmScheduler.next(emptyList(), after, auckland))
    }

    @Test
    fun theSoonerOfTwoAlarmsWins() {
        val monday = onOrAfter(LocalDate(2026, 10, 1), DayOfWeek.MONDAY)
        val early = alarm(setOf(DayOfWeek.MONDAY)).copy(id = "early", time = LocalTime(6, 0))
        val late = alarm(setOf(DayOfWeek.MONDAY)).copy(id = "late", time = LocalTime(8, 0))
        val after = monday.atStartOfDayIn(auckland)
        assertEquals("early", AlarmScheduler.next(listOf(late, early), after, auckland)?.alarm?.id)
    }

    @Test
    fun smartWakeFiresOnlyInsideTheWindowOnLightSleep() {
        val monday = onOrAfter(LocalDate(2026, 10, 1), DayOfWeek.MONDAY)
        val alarm = alarm(setOf(DayOfWeek.MONDAY)).copy(smartWake = 30.minutes)
        val scheduled = monday.atTime(wake).toInstant(auckland)
        val open = scheduled - 30.minutes
        assertTrue(SmartWake.shouldFire(alarm, open, auckland, SleepStage.LIGHT, connected = true))
        assertTrue(
            SmartWake.shouldFire(
                alarm,
                scheduled - 1.milliseconds,
                auckland,
                SleepStage.LIGHT,
                connected = true,
            ),
        )
        assertFalse(SmartWake.shouldFire(alarm, scheduled, auckland, SleepStage.LIGHT, connected = true))
        assertFalse(SmartWake.shouldFire(alarm, open - 1.milliseconds, auckland, SleepStage.LIGHT, connected = true))
        assertFalse(SmartWake.shouldFire(alarm, open, auckland, SleepStage.DEEP, connected = true))
        assertFalse(SmartWake.shouldFire(alarm, open, auckland, SleepStage.LIGHT, connected = false))
        assertFalse(SmartWake.shouldFire(alarm, open, auckland, null, connected = true))
        assertFalse(
            SmartWake.shouldFire(
                alarm.copy(smartWake = Duration.ZERO),
                open,
                auckland,
                SleepStage.LIGHT,
                connected = true,
            ),
        )
    }

    @Test
    fun anEarlyBuzzArmsTheFollowingOccurrence() {
        val monday = onOrAfter(LocalDate(2026, 10, 1), DayOfWeek.MONDAY)
        val alarm = alarm(setOf(DayOfWeek.MONDAY)).copy(smartWake = 30.minutes)
        val scheduled = monday.atTime(wake).toInstant(auckland)
        val tick = decideTick(
            alarms = listOf(alarm),
            armedFor = null,
            now = scheduled - 10.minutes,
            zone = auckland,
            stage = SleepStage.LIGHT,
            connected = true,
            alreadyBuzzed = { _, _ -> false },
        )
        assertTrue(tick is AlarmTick.FireEarly)
        val early = tick as AlarmTick.FireEarly
        assertEquals(scheduled, early.occurrence)
        assertEquals(monday.plus(1, DateTimeUnit.WEEK).atTime(wake).toInstant(auckland), early.then)
    }

    @Test
    fun aBuzzAlreadySentDoesNotFireAgain() {
        val monday = onOrAfter(LocalDate(2026, 10, 1), DayOfWeek.MONDAY)
        val alarm = alarm(setOf(DayOfWeek.MONDAY)).copy(smartWake = 30.minutes)
        val scheduled = monday.atTime(wake).toInstant(auckland)
        val tick = decideTick(
            alarms = listOf(alarm),
            armedFor = null,
            now = scheduled - 10.minutes,
            zone = auckland,
            stage = SleepStage.LIGHT,
            connected = true,
            alreadyBuzzed = { _, _ -> true },
        )
        assertEquals(AlarmTick.None, tick)
    }

    @Test
    fun aReachedOccurrenceIsRearmedAndADisabledListIsDisarmed() {
        val monday = onOrAfter(LocalDate(2026, 10, 1), DayOfWeek.MONDAY)
        val alarm = alarm(setOf(DayOfWeek.MONDAY))
        val scheduled = monday.atTime(wake).toInstant(auckland)
        val following = monday.plus(1, DateTimeUnit.WEEK).atTime(wake).toInstant(auckland)
        val rearm = decideTick(
            alarms = listOf(alarm),
            armedFor = scheduled,
            now = scheduled,
            zone = auckland,
            stage = null,
            connected = true,
            alreadyBuzzed = { _, _ -> false },
        )
        assertEquals(AlarmTick.Rearm(following), rearm)
        val disarm = decideTick(
            alarms = listOf(alarm.copy(enabled = false)),
            armedFor = scheduled,
            now = scheduled,
            zone = auckland,
            stage = null,
            connected = false,
            alreadyBuzzed = { _, _ -> false },
        )
        assertEquals(AlarmTick.Disarm, disarm)
    }

    private fun alarm(days: Set<DayOfWeek>) = StrapAlarm(
        id = "wake",
        time = wake,
        weekdays = days,
        smartWake = Duration.ZERO,
        enabled = true,
    )

    private fun onOrAfter(start: LocalDate, day: DayOfWeek): LocalDate {
        var date = start
        while (date.dayOfWeek != day) date = date.plus(1, DateTimeUnit.DAY)
        return date
    }
}

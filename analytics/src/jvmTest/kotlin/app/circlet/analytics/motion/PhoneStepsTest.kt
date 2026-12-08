package app.circlet.analytics.motion

import app.circlet.core.StepReading
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneStepsTest {
    private val date = LocalDate(2026, 10, 13)
    private val midnight = date.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()

    private fun at(minute: Long, count: Long, secondMs: Long = 0) = StepReading(midnight + minute * 60_000 + secondMs, count)

    @Test
    fun theFirstReadingOnlySetsTheBaseline() {
        assertEquals(emptyMap<Long, Double>(), phoneStepsPerMinute(listOf(at(10, 5_000))))
    }

    @Test
    fun aRiseIsSpreadEvenlyOverTheMinutesBetweenReadings() {
        val minutes = phoneStepsPerMinute(listOf(at(10, 1_000), at(13, 1_400)))
        assertEquals(listOf(10L, 11L, 12L, 13L), minutes.keys.map { it - midnight / 60_000 })
        assertEquals(listOf(100.0, 100.0, 100.0, 100.0), minutes.values.toList())
    }

    @Test
    fun aRiseInsideOneMinuteStaysInThatMinute() {
        val minutes = phoneStepsPerMinute(listOf(at(5, 100), at(5, 130, 40_000)))
        assertEquals(mapOf(midnight / 60_000 + 5 to 30.0), minutes)
    }

    @Test
    fun aGapOfAnHourIsSpreadButALongerOneLandsOnTheLaterMinute() {
        val hour = phoneStepsPerMinute(listOf(at(0, 0), at(60, 610)))
        assertEquals(61, hour.size)
        assertEquals(10.0, hour.values.first(), 1e-9)

        val longer = phoneStepsPerMinute(listOf(at(0, 0), at(61, 610)))
        assertEquals(mapOf(midnight / 60_000 + 61 to 610.0), longer)
    }

    @Test
    fun aCounterThatDropsRestartedFromZero() {
        val minutes = phoneStepsPerMinute(listOf(at(1, 9_000), at(2, 40)))
        assertEquals(40.0, minutes.values.sum(), 1e-9)
    }

    @Test
    fun millisecondTimestampReversalsDoNotAddTheWholeCounter() {
        val readings = listOf(
            at(0, 55_493),
            at(10, 57_394, 500), at(10, 57_395, 499), at(10, 57_396, 901),
            at(20, 68_223, 541), at(20, 68_224, 540), at(20, 68_225, 940),
            at(30, 68_450),
        )
        assertEquals(12_957, phoneStepsOnDay(readings, TimeZone.UTC, date))
    }

    @Test
    fun todaysTimestampReversalsDoNotAddFalseResets() {
        val readings = listOf(
            at(0, 68_450),
            at(10, 69_506, 657), at(10, 69_507, 656), at(10, 69_511, 3_409),
            at(20, 69_717, 643), at(20, 69_718, 642), at(20, 69_719, 1_058),
            at(30, 71_417),
        )
        assertEquals(2_967, phoneStepsOnDay(readings, TimeZone.UTC, date))
    }

    @Test
    fun staleCountsDoNotLowerTheBaselineOrDoubleCountTheRecovery() {
        val readings = listOf(at(0, 100), at(1, 110), at(1, 109, 1), at(1, 110, 2), at(2, 115))
        assertEquals(15.0, phoneStepsPerMinute(readings).values.sum(), 1e-9)
    }

    @Test
    fun equalTimestampsKeepTheHighestCounterInEitherInputOrder() {
        for (counts in listOf(listOf(130L, 120L), listOf(120L, 130L))) {
            val readings = listOf(at(0, 100)) + counts.map { at(1, it) } + at(2, 140)
            assertEquals(40.0, phoneStepsPerMinute(readings).values.sum(), 1e-9)
        }
    }

    @Test
    fun aResetInitiallyTooCloseIsCountedOnceLaterReadingsConfirmIt() {
        val readings = listOf(at(0, 9_000), at(0, 10, 500), at(0, 20, 1_000), at(1, 50))
        assertEquals(50.0, phoneStepsPerMinute(readings).values.sum(), 1e-9)
    }

    @Test
    fun readingsOutOfOrderAndRepeatedAreTidied() {
        val minutes = phoneStepsPerMinute(listOf(at(3, 130), at(1, 100), at(1, 100), at(3, 130)))
        assertEquals(30.0, minutes.values.sum(), 1e-9)
    }

    @Test
    fun theDayTotalCountsOnlyTheMinutesOfThatDate() {
        val before = StepReading(midnight - 60_000, 1_000)
        val total = phoneStepsOnDay(listOf(before, at(1, 1_300), at(24 * 60 - 1, 2_000)), TimeZone.UTC, date)
        // The first rise straddles midnight over the last minute of the day before and minutes 0 and 1.
        assertEquals(200 + 700, total)
    }

    @Test
    fun theDayUsesTheLocalZone() {
        val zone = TimeZone.of("Asia/Kolkata")
        val start = date.atStartOfDayIn(zone).toEpochMilliseconds()
        val readings = listOf(StepReading(start + 60_000, 10), StepReading(start + 5 * 60_000, 510))
        assertEquals(500, phoneStepsOnDay(readings, zone, date))
        assertNull(phoneStepsOnDay(readings, zone, date.plus(1, DateTimeUnit.DAY)))
    }

    @Test
    fun noUsableReadingsGiveNoCount() {
        assertNull(phoneStepsOnDay(emptyList(), TimeZone.UTC, date))
        assertNull(phoneStepsOnDay(listOf(at(5, 100)), TimeZone.UTC, date))
        assertNull(phoneStepsOnDay(listOf(at(5, 100), at(6, 150)), TimeZone.UTC, date.plus(1, DateTimeUnit.DAY)))
    }
}

package app.circlet.analytics.sleep

import app.circlet.core.AbsentReason
import app.circlet.core.Confidence
import app.circlet.core.DaySummary
import app.circlet.core.Metric
import app.circlet.core.Profile
import app.circlet.core.Sex
import app.circlet.core.SleepKind
import app.circlet.core.SleepSession
import app.circlet.core.emptyDay
import kotlin.math.exp
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepScoringTest {
    @Test
    fun consistencyComparesSleepAndWakeTimesWithRecencyWeightsAndExponentialDecay() {
        val usual = SleepClockTimes(23 * 60 + 50, 7 * 60)
        assertEquals(100.0, sleepConsistency(usual, List(4) { usual })!!, 1e-9)
        // Past midnight is 20 minutes later, not a day earlier: 20 + 40 = 60 minutes apart.
        val expectedOne = 102.67 * exp(-0.002520 * 60.0)
        assertEquals(expectedOne, sleepConsistency(SleepClockTimes(10, 7 * 60 + 40), listOf(usual))!!, 1e-9)
        // A 120-minute shift on the most recent night hurts more than the same shift 4 nights ago.
        val shifted = SleepClockTimes(23 * 60 + 50, 9 * 60)
        val recentShift = sleepConsistency(usual, listOf(usual, usual, usual, shifted))!!
        val oldShift = sleepConsistency(usual, listOf(shifted, usual, usual, usual))!!
        assertTrue("recentShift=$recentShift oldShift=$oldShift", recentShift < oldShift)
        // Two nights re-normalise the first two recency weights (0.3800 and 0.2755).
        val twoGap = (0.3800 * 120.0 + 0.2755 * 0.0) / (0.3800 + 0.2755)
        assertEquals(102.67 * exp(-0.002520 * twoGap), sleepConsistency(usual, listOf(usual, shifted))!!, 1e-9)
        // Extreme 12-hour shift decays close to zero and stays in 0..100.
        val opposite = sleepConsistency(SleepClockTimes(11 * 60, 19 * 60), List(4) { usual })!!
        assertTrue("opposite=$opposite", opposite in 0.0..5.0)
        assertNull(sleepConsistency(usual, emptyList()))
    }

    @Test
    fun consistencyConfidenceStaysLowUntilFourPriorNightsExist() {
        val zone = TimeZone.UTC
        val today = LocalDate(2026, 6, 10)
        val profile = Profile(null, 30, Sex.MALE, 175.0, 70.0, null, emptyList())
        fun nightSession(d: LocalDate) = SleepSession(
            id = "main-$d",
            kind = SleepKind.MAIN,
            start = d.minus(1, DateTimeUnit.DAY).atTime(23, 0).toInstant(zone),
            end = d.atTime(7, 0).toInstant(zone),
            epochs = emptyList(),
            cycles = emptyList(),
            latency = Duration.ZERO,
            efficiency = Metric.of(90, Confidence.MEDIUM),
            wakeEvents = emptyList(),
            timeInBed = 8.hours,
            timeAsleep = 7.hours,
        )
        fun priorDay(ago: Int): DaySummary {
            val d = today.minus(ago, DateTimeUnit.DAY)
            return emptyDay(d, AbsentReason.NOT_ENOUGH_DATA).copy(
                sleep = Metric.of(nightSession(d), Confidence.MEDIUM),
            )
        }
        val seg = SleepSegments(
            series = AlignedSeries(emptyList(), emptyList(), emptyList(), emptyList(), worn = false),
            main = Metric.of(nightSession(today), Confidence.MEDIUM),
            naps = emptyList(),
        )
        val withThree = finishSleep(seg, (3 downTo 1).map(::priorDay), zone, today, profile)
        assertEquals(Confidence.LOW, withThree.consistency.index.confidence)
        val withFour = finishSleep(seg, (4 downTo 1).map(::priorDay), zone, today, profile)
        assertEquals(Confidence.MEDIUM, withFour.consistency.index.confidence)
        assertEquals(100.0, withFour.consistency.index.value!!, 1e-9)
    }

    @Test
    fun performanceBlendsHoursEfficiencyAndConsistency() {
        // A typical WHOOP night: 60 % of need, 87 % efficient, 74 % consistent -> 68.
        assertEquals(68.0, blendedSleepPerformance(60.0, 87.0, 74.0), 0.5)
        assertEquals(100.0, blendedSleepPerformance(100.0, 95.0, 90.0), 1e-9)
    }

    @Test
    fun performanceFallsBackToHoursAlone() {
        assertEquals(10.5 + 0.917 * 80.0, blendedSleepPerformance(80.0, null, 74.0), 1e-9)
    }
}

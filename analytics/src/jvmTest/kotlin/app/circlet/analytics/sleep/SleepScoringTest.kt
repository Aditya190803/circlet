package app.circlet.analytics.sleep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SleepScoringTest {
    @Test
    fun consistencyComparesSleepAndWakeTimesWithTheNightsBefore() {
        val usual = SleepClockTimes(23 * 60 + 50, 7 * 60)
        assertEquals(91.2, sleepConsistency(usual, List(3) { usual })!!, 1e-9)
        // Past midnight is 20 minutes later, not a day earlier: 20 + 40 minutes apart.
        assertEquals(91.2 - 0.138 * 60, sleepConsistency(SleepClockTimes(10, 7 * 60 + 40), listOf(usual))!!, 1e-9)
        assertEquals(0.0, sleepConsistency(SleepClockTimes(11 * 60, 19 * 60), List(3) { usual })!!, 1e-9)
        assertNull(sleepConsistency(usual, emptyList()))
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

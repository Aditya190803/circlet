package app.circlet.analytics.sleep

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertEquals
import org.junit.Test

class SleepScoringTest {
    private fun minutes(n: Long) = n.minutes

    @Test
    fun debtCarriesPartOfYesterdayAndHalfOfLastNightsShortfall() {
        // WHOOP export: 100 min owed, 476 min need without debt, 405 min asleep -> about 100 min.
        assertEquals(100L, carriedSleepDebt(minutes(100), minutes(476), minutes(405)).inWholeMinutes)
    }

    @Test
    fun debtIsCappedAndNeverNegative() {
        assertEquals(DEBT_CAP, carriedSleepDebt(minutes(127), minutes(500), minutes(200)))
        assertEquals(Duration.ZERO, carriedSleepDebt(Duration.ZERO, minutes(400), minutes(600)))
    }

    @Test
    fun aMissingNightOnlyDecaysTheOldDebt() {
        assertEquals(65L, carriedSleepDebt(minutes(100), minutes(480), null).inWholeMinutes)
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

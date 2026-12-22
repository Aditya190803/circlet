package app.circlet.analytics.sleep

import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NightPhaseTest {
    @Test
    fun phaseRunsFromEarlyToLateAndThenHolds() {
        assertEquals(-1.0, nightPhase(0), 1e-9)
        assertEquals(0.0, nightPhase(3 * 3600), 1e-9)
        assertEquals(1.0, nightPhase(6 * 3600), 1e-9)
        assertEquals(1.0, nightPhase(10 * 3600), 1e-9)
    }

    @Test
    fun theSameSignalsReadDeeperEarlyAndMoreRemLate() {
        // Every feature rises and falls together, so some epochs lean REM and some lean deep.
        val epochs = 240
        val wave = List(epochs) { 1.0 + 0.5 * sin(it / 9.0) }
        val features = CardioEpochFeatures(
            motion = List(epochs) { 0.01 },
            hr = List(epochs) { 55.0 },
            hrSd = wave, rmssd = wave.map { it * 40 }, lfhf = wave, rk = wave, sdnn = wave.map { it * 50 },
        )
        fun deepAndRem(offset: Int) = classifyCardioEpochs(features, startOffsetSec = offset).let { night ->
            night.deepFlag.count { it } to night.base.stages.count { it == OsStage.REM }
        }
        val early = deepAndRem(0)
        val late = deepAndRem(6 * 3600)
        assertTrue("deep $early $late", early.first > late.first)
        assertTrue("rem $early $late", late.second > early.second)
    }
}

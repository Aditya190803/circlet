package app.circlet.ui.health

import app.circlet.core.HealthspanFactor
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthspanFormatTest {
    @Test fun readingsUseWhoopUnits() {
        assertEquals("5:57" to "h", HealthspanFactor.HOURS_OF_SLEEP.reading(5.95))
        assertEquals("5:46" to "h", HealthspanFactor.ZONES_1_3.reading(346.0))
        assertEquals("10,705" to "Steps", HealthspanFactor.STEPS.reading(10_705.0))
        assertEquals("70%" to "", HealthspanFactor.SLEEP_CONSISTENCY.reading(69.6))
    }

    @Test fun gapAndYearsRoundToOneDecimal() {
        assertEquals("0.9" to "years older", ageGap(24.0, 23.1))
        assertEquals("1.5" to "years younger", ageGap(28.5, 30.0))
        assertEquals("0.0" to "on track", ageGap(30.02, 30.0))
        assertEquals("+1.1", signedYears(1.07))
        assertEquals("−0.5", signedYears(-0.5))
        assertEquals("0.0", signedYears(-0.04))
    }

    @Test fun barPositionsClampToTheScale() {
        val scale = HealthspanFactor.STEPS.scale()
        assertEquals(0.5f, scale.position(8_000.0), 1e-6f)
        assertEquals(1f, scale.position(30_000.0), 1e-6f)
    }

    @Test fun paceWordsFollowWhoop() {
        assertEquals("Reversing", paceWord(-0.2))
        assertEquals("Slowing", paceWord(0.7))
        assertEquals("Steady", paceWord(1.0))
        assertEquals("Accelerated", paceWord(1.6))
    }
}

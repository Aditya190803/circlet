package app.circlet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StrengthLogTest {
    @Test
    fun setsSurviveStorage() {
        val sets = listOf(StrengthSet("Bench press", 8, 62.5), StrengthSet("Pull-up", 10, 0.0))
        assertEquals(sets, StrengthLog.decode(StrengthLog.encode(sets)))
    }

    @Test
    fun brokenLinesAreSkipped() {
        assertEquals(listOf(StrengthSet("Squat", 5, 100.0)), StrengthLog.decode("Squat\t5\t100.0\n\nRow\tx\t20\nRow\t0\t20"))
    }

    @Test
    fun theOneRepMaxIsOnlyEstimatedWhereItHolds() {
        assertEquals(100.0, StrengthSet("Squat", 1, 100.0).oneRepMaxKg!!, 1e-9)
        assertEquals(120.0, StrengthSet("Squat", 6, 100.0).oneRepMaxKg!!, 1e-9)
        assertNull(StrengthSet("Squat", 20, 60.0).oneRepMaxKg)
        assertNull(StrengthSet("Pull-up", 10, 0.0).oneRepMaxKg)
    }
}

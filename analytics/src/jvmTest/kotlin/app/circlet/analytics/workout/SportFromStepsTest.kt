package app.circlet.analytics.workout

import app.circlet.core.Sport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SportFromStepsTest {
    private fun named(vararg stepsEachMinute: Int): Sport? =
        sportFromSteps(stepsEachMinute.withIndex().associate { (i, n) -> i.toLong() to n.toDouble() }, 0, stepsEachMinute.size * 60 - 1)

    @Test
    fun steadyStepsNameAWalkAndFastOnesARun() {
        assertEquals(Sport.WALKING, named(100, 110, 0, 95, 105, 20, 100))
        assertEquals(Sport.WALKING, named(50, 50, 50))
        assertEquals(Sport.RUNNING, named(90, 160, 165, 158, 0, 170))
    }

    @Test
    fun fewOrNoStepsLeaveTheSportOpen() {
        assertNull(named(0, 0, 0, 0))
        assertNull(named(100, 0, 20, 30, 90, 10, 0))
        assertNull(sportFromSteps(emptyMap(), 0, 900))
    }
}

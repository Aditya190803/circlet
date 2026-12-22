package app.circlet.analytics.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class Vo2RestingTest {
    @Test
    fun oneHighNightBarelyMovesTheRestingUsedForVo2Max() {
        val prior = List(20) { 50.0 }
        assertEquals(50.0, settledResting(prior, 62.0)!!, 1e-9)
    }

    @Test
    fun onlyTheLastThirtyNightsCount() {
        val prior = List(40) { 70.0 } + List(29) { 50.0 }
        assertEquals(50.0, settledResting(prior, 50.0)!!, 1e-9)
    }

    @Test
    fun aFirstNightUsesItsOwnResting() {
        assertEquals(55.0, settledResting(emptyList(), 55.0)!!, 1e-9)
    }
}

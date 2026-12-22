package app.circlet.core

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CycleTest {
    private val first = LocalDate(2026, 10, 1)
    private fun day(offset: Int) = first.plus(offset, DateTimeUnit.DAY)
    private fun period(offset: Int) = (offset until offset + 5).map(::day)

    @Test
    fun aMissedDayInsideAPeriodDoesNotStartANewOne() {
        assertEquals(listOf(day(0), day(28)), periodStarts(period(0) - day(2) + period(28)))
    }

    @Test
    fun theNextPeriodFollowsTheAverageLength() {
        val view = cycleView((period(0) + period(28) + period(58)).toSet(), day(70))
        assertEquals(29, view.length)
        assertEquals(13, view.day)
        assertEquals(day(87), view.nextPeriod)
    }

    @Test
    fun phasesAreCountedBackFromTheNextPeriod() {
        val logged = (period(0) + period(28)).toSet()
        fun phase(offset: Int) = phaseOn(day(offset), logged, periodStarts(logged), 28)
        assertEquals(CyclePhase.PERIOD, phase(3))
        assertEquals(CyclePhase.FOLLICULAR, phase(8))
        assertEquals(CyclePhase.OVULATORY, phase(14))
        assertEquals(CyclePhase.LUTEAL, phase(20))
        assertNull(phase(60))
    }

    @Test
    fun oneLoggedPeriodPredictsNothing() {
        val view = cycleView(period(0).toSet(), day(10))
        assertNull(view.length)
        assertNull(view.nextPeriod)
        assertNull(view.phase)
        assertEquals(11, view.day)
    }

    @Test
    fun aStaleLogStopsCounting() {
        assertNull(cycleView((period(0) + period(28)).toSet(), day(200)).day)
    }
}

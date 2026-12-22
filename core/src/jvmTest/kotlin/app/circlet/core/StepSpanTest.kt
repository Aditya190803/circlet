package app.circlet.core

import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StepSpanTest {
    private val start = Instant.fromEpochSeconds(1_760_000_000)

    private fun span(from: Int, until: Int, count: Long) = StepSpan(start + from.minutes, start + until.minutes, count)

    @Test
    fun spansKeepTheirTotal() {
        assertEquals(350L, listOf(span(0, 10, 100), span(200, 290, 250)).asReadings().risen())
    }

    @Test
    fun aLongSpanIsReportedEveryHalfHourSoItsStepsSpread() {
        val readings = listOf(span(0, 120, 400)).asReadings()
        assertEquals(listOf(0L, 100L, 200L, 300L, 400L), readings.map { it.count })
    }

    @Test
    fun overlappingSpansNeverRunBackwards() {
        val readings = listOf(span(0, 30, 90), span(20, 50, 60), span(25, 40, 10)).asReadings()
        assertTrue(readings.zipWithNext().all { (a, b) -> a.epochMs <= b.epochMs && a.count <= b.count })
        assertEquals(150L, readings.risen())
    }

    @Test
    fun aRestartedCounterStillAddsUp() {
        assertEquals(70L, listOf(StepReading(1, 500), StepReading(2, 550), StepReading(3, 20)).risen())
    }
}

package app.circlet.data.health

import app.circlet.core.Sport
import app.circlet.core.StepReading
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthReadTest {
    private val start = Instant.fromEpochSeconds(1_766_000_000)
    private val run = HealthWorkout("a", Sport.RUNNING, start, start + 40.minutes)
    private fun same(from: Int, until: Int) =
        sameWorkout(run, (start + from.minutes).toEpochMilliseconds(), (start + until.minutes).toEpochMilliseconds())

    @Test
    fun aWorkoutTheStrapAlreadyFoundIsRecognised() {
        assertTrue(same(3, 38))
        assertTrue(same(-10, 25))
        assertFalse(same(35, 90))
        assertFalse(same(60, 90))
    }

    @Test
    fun aDayUsesWhicheverSourceCountedMore() {
        val phone = listOf(StepReading(1, 100), StepReading(2, 900))
        val watch = listOf(StepReading(1, 0), StepReading(2, 1_200))
        assertEquals(watch, fullerSteps(phone, watch))
        assertEquals(phone, fullerSteps(phone, listOf(StepReading(1, 0), StepReading(2, 700))))
        assertEquals(phone, fullerSteps(phone, emptyList()))
    }
}

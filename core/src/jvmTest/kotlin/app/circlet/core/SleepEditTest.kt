package app.circlet.core

import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepEditTest {
    private val now = Instant.parse("2026-06-15T12:00:00Z")

    @Test
    fun aSleepWindowNeedsAWakeAfterBedNotInTheFutureAndUnderADay() {
        val bed = now - 8.hours
        assertEquals("Wake time has to be after bed time.", rejectedSleepWindow(bed, bed, now))
        assertEquals("Wake time cannot be in the future.", rejectedSleepWindow(bed, now + 1.seconds, now))
        assertEquals(
            "Sleep has to be shorter than 24 hours.",
            rejectedSleepWindow(now - 24.hours, now, now),
        )
        assertNull(rejectedSleepWindow(now - 24.hours + 1.seconds, now, now))
        assertNull(rejectedSleepWindow(bed, now, now))
    }

    @Test
    fun anEditIsEmptyOnlyWhenItChangesNothing() {
        val bed = now - 3600.seconds
        assertTrue(SleepEdit().isEmpty)
        assertFalse(SleepEdit(deleted = true).isEmpty)
        assertFalse(SleepEdit(rejectedNaps = setOf(bed)).isEmpty)
        assertEquals(bed to now, SleepEdit(start = bed, end = now).window)
        assertNull(SleepEdit(start = bed).window)
        assertNull(SleepEdit(start = bed, end = now, deleted = true).window)
    }
}

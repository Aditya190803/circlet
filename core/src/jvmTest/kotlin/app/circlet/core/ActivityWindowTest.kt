package app.circlet.core

import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActivityWindowTest {
    private val now = Instant.parse("2026-06-15T12:00:00Z")

    @Test
    fun aWindowHasToEndAfterItStartsAndNotInTheFuture() {
        assertEquals("The activity has to end after it starts.", rejectedActivityWindow(now, now, now))
        assertEquals(
            "The activity has to end after it starts.",
            rejectedActivityWindow(now, now - 1.seconds, now),
        )
        assertEquals(
            "The activity cannot end in the future.",
            rejectedActivityWindow(now - 60.seconds, now + 1.seconds, now),
        )
        assertEquals(
            "An activity cannot be longer than 24 hours.",
            rejectedActivityWindow(now - 24.hours - 1.seconds, now, now),
        )
        assertNull(rejectedActivityWindow(now - 24.hours, now, now))
        assertNull(rejectedActivityWindow(now - 60.seconds, now, now))
        assertNull(rejectedActivityWindow(now + 60.seconds, now + 120.seconds, now + 120.seconds))
    }
}

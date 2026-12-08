package app.circlet.ui.design

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class SecondsFromTest {
    private val midnight = Instant.parse("2026-10-04T00:00:00Z")

    @Test fun roundsDownLikeJavaDuration() {
        assertEquals(-1L, secondsFrom(midnight, midnight - 500.milliseconds))
        assertEquals(0L, secondsFrom(midnight, midnight + 999.milliseconds))
        assertEquals(-2L, secondsFrom(midnight, midnight - 1001.milliseconds))
        assertEquals(3600L, secondsFrom(midnight, midnight + 3_600_000.milliseconds))
    }
}

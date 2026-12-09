package app.circlet.ui.day

import app.circlet.core.Confidence
import app.circlet.core.Metric
import app.circlet.core.SleepKind
import app.circlet.core.SleepSession
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartSettleTest {
    private val start = Instant.parse("2026-12-06T23:00:00Z")
    private val night = SleepSession(
        "n", SleepKind.MAIN, start, start + 8.hours, emptyList(), emptyList(),
        Duration.ZERO, Metric.of(95, Confidence.HIGH), emptyList(), 8.hours, 7.hours,
    )

    @Test fun earlyWhenTheLowestFallsInTheFirstHalf() {
        val settle = heartSettle(night, start + 165.minutes)!!
        assertEquals(165.minutes, settle.afterSleep)
        assertTrue(settle.early)
        assertFalse(heartSettle(night, start + 6.hours)!!.early)
    }

    @Test fun nothingWhenTheTimeIsMissingOrOutsideTheNight() {
        assertNull(heartSettle(night, null))
        assertNull(heartSettle(night, start - 60.seconds))
        assertNull(heartSettle(night, start + 9.hours))
    }

    @Test fun stressReadsOnWhoopsZeroToThreeScale() {
        assertEquals("1.4", app.circlet.ui.design.stressOnThree(45.0))
        assertEquals("3.0", app.circlet.ui.design.stressOnThree(120.0))
    }
}

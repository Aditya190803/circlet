package app.circlet.ui.day

import app.circlet.core.Confidence
import app.circlet.core.Metric
import app.circlet.core.SleepKind
import app.circlet.core.SleepSession
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartSettleTest {
    private val start = Instant.parse("2026-12-06T23:00:00Z")
    private val night = SleepSession(
        "n", SleepKind.MAIN, start, start.plus(Duration.ofHours(8)), emptyList(), emptyList(),
        Duration.ZERO, Metric.of(95, Confidence.HIGH), emptyList(), Duration.ofHours(8), Duration.ofHours(7),
    )

    @Test fun earlyWhenTheLowestFallsInTheFirstHalf() {
        val settle = heartSettle(night, start.plus(Duration.ofMinutes(165)))!!
        assertEquals(Duration.ofMinutes(165), settle.afterSleep)
        assertTrue(settle.early)
        assertFalse(heartSettle(night, start.plus(Duration.ofHours(6)))!!.early)
    }

    @Test fun nothingWhenTheTimeIsMissingOrOutsideTheNight() {
        assertNull(heartSettle(night, null))
        assertNull(heartSettle(night, start.minusSeconds(60)))
        assertNull(heartSettle(night, start.plus(Duration.ofHours(9))))
    }

    @Test fun stressReadsOnWhoopsZeroToThreeScale() {
        assertEquals("1.4", app.circlet.ui.design.stressOnThree(45.0))
        assertEquals("3.0", app.circlet.ui.design.stressOnThree(120.0))
    }
}

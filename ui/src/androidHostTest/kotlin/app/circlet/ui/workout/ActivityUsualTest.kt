package app.circlet.ui.workout

import app.circlet.core.Activity
import app.circlet.core.ActivitySource
import app.circlet.core.Confidence
import app.circlet.core.Metric
import app.circlet.core.Sport
import app.circlet.core.ZoneMinutes
import app.circlet.ui.more.BreatheMode
import app.circlet.ui.more.phaseAt
import app.circlet.ui.trends.DayPoint
import app.circlet.ui.trends.monthAverages
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityUsualTest {
    private val now = Instant.parse("2026-12-22T10:00:00Z")

    private fun walk(ago: Int, strain: Double, sport: Sport = Sport.WALKING) = Activity(
        id = "$sport-$ago", source = ActivitySource.AUTO, sport = sport, sportConfidence = null,
        start = now - ago.days, end = now - ago.days + 20.minutes, strain = Metric.of(strain, Confidence.HIGH),
        averageHeartRateBpm = Metric.of(120, Confidence.HIGH), maxHeartRateBpm = Metric.of(140, Confidence.HIGH),
        calories = Metric.of(100, Confidence.HIGH), zoneMinutes = ZoneMinutes.of(10, 10, 0, 0, 0, 0), heartRateRecovery = null,
    )

    @Test
    fun comparesOnlyWithTheSameSportInTheMonthBefore() {
        val today = walk(0, 9.0)
        val others = listOf(walk(1, 4.0), walk(2, 5.0), walk(40, 20.0), walk(3, 18.0, Sport.RUNNING))
        assertNull(usualFor(today, others + today))
        val usual = usualFor(today, others + today + walk(4, 6.0))!!
        assertEquals(3, usual.count)
        assertEquals(5.0, usual.strain!!, 1e-9)
        assertEquals(0.5f, usual.zoneShares[1], 1e-6f)
    }

    @Test
    fun monthAveragesKeepTheMonthsApart() {
        val points = listOf(DayPoint(LocalDate(2026, 11, 30), 40.0), DayPoint(LocalDate(2026, 12, 1), 60.0), DayPoint(LocalDate(2026, 12, 2), null), DayPoint(LocalDate(2026, 12, 3), 70.0))
        assertEquals(65.0 to 40.0, monthAverages(points, YearMonth(2026, 12)))
        assertNull(monthAverages(points, YearMonth(2027, 2)).first)
    }

    @Test
    fun relaxingBreathsAreLongerOutThanIn() {
        val share = BreatheMode.RELAX.inhaleShare
        assertTrue(phaseAt(3_900, 6.0, share).inhaling)
        assertFalse(phaseAt(4_100, 6.0, share).inhaling)
        assertEquals(1f, phaseAt(4_000, 6.0, share).fill, 0.01f)
        assertTrue(BreatheMode.entries.all { it.pace in it.paces.indices })
    }
}

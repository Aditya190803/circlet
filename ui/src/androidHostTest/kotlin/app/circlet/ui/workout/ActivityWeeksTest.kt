package app.circlet.ui.workout

import app.circlet.core.AbsentReason
import app.circlet.core.Activity
import app.circlet.core.ActivitySource
import app.circlet.core.Confidence
import app.circlet.core.Metric
import app.circlet.core.Sport
import app.circlet.core.ZoneMinutes
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityWeeksTest {
    /** A Tuesday. */
    private val today = LocalDate(2026, 12, 29)

    private fun activity(sport: Sport, minutes: Int, strain: Double?): Activity {
        val start = Instant.parse("2026-12-28T09:00:00Z")
        return Activity(
            id = "$sport-$minutes", source = ActivitySource.AUTO, sport = sport, sportConfidence = null, start = start, end = start + minutes.minutes,
            strain = if (strain == null) Metric.absent(AbsentReason.NOT_WORN) else Metric.of(strain, Confidence.HIGH),
            averageHeartRateBpm = Metric.absent(AbsentReason.NOT_ENOUGH_DATA), maxHeartRateBpm = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
            calories = Metric.absent(AbsentReason.NOT_ENOUGH_DATA), zoneMinutes = ZoneMinutes.ZERO, heartRateRecovery = null,
        )
    }

    private val days = listOf(
        ActivityDay(today, listOf(activity(Sport.WALKING, 32, 3.2))),
        ActivityDay(LocalDate(2026, 12, 28), listOf(activity(Sport.RUNNING, 34, 8.4), activity(Sport.WALKING, 20, 2.0))),
        ActivityDay(LocalDate(2026, 12, 27), listOf(activity(Sport.CYCLING, 82, 11.8))),
        ActivityDay(LocalDate(2026, 12, 15), listOf(activity(Sport.STRENGTH, 40, null))),
    )

    @Test
    fun weeksStartOnMondayAndKeepTheOrder() {
        val weeks = weeksOf(days, null)
        assertEquals(listOf(LocalDate(2026, 12, 28), LocalDate(2026, 12, 21), LocalDate(2026, 12, 14)), weeks.map { it.start })
        assertEquals(3, weeks.first().activities.size)
    }

    @Test
    fun aSportLeavesOutTheOthersAndTheWeeksWithoutIt() {
        val weeks = weeksOf(days, Sport.WALKING)
        assertEquals(1, weeks.size)
        assertEquals(listOf(32L, 20L), weeks.single().activities.map { (it.end - it.start).inWholeMinutes })
    }

    @Test
    fun sportsAreListedMostFrequentFirst() {
        assertEquals(listOf(Sport.WALKING, Sport.RUNNING, Sport.CYCLING, Sport.STRENGTH), sportsByCount(days))
    }

    @Test
    fun namesAWeekByItsDatesOnceItIsNotRecent() {
        assertEquals("This week", weekTitle(LocalDate(2026, 12, 28), today))
        assertEquals("Last week", weekTitle(LocalDate(2026, 12, 21), today))
        assertEquals("Dec 14 to 20", weekTitle(LocalDate(2026, 12, 14), today))
        assertEquals("Nov 30 to Dec 6", weekTitle(LocalDate(2026, 11, 30), today))
        assertEquals("Dec 15 to 21, 2025", weekTitle(LocalDate(2025, 12, 15), today))
    }

    @Test
    fun sumsHowManyAndHowLong() {
        assertEquals("3 activities, 1 h 26 min", weekTotal(weeksOf(days, null).first().activities))
        assertEquals("1 activity, 34 min", weekTotal(listOf(activity(Sport.RUNNING, 34, 8.4))))
    }

    @Test
    fun rowsSayWhichDay() {
        assertEquals("Today", rowDay(today, today))
        assertEquals("Yesterday", rowDay(LocalDate(2026, 12, 28), today))
        assertEquals("Sun 27", rowDay(LocalDate(2026, 12, 27), today))
    }

    @Test
    fun theChartTakesTheHardestOfEachDayAndLeavesTheRestEmpty() {
        val chart = strainWeeks(weeksOf(days, null), today)
        assertEquals(listOf(LocalDate(2026, 12, 7), LocalDate(2026, 12, 14), LocalDate(2026, 12, 21), LocalDate(2026, 12, 28)), chart.map { it.start })
        assertEquals(listOf(8.4, 3.2, null, null, null, null, null), chart.last().hardest)
        assertEquals(2, chart.last().elapsed)
        assertEquals(11.8, chart[2].hardest.last()!!, 0.0)
        // An activity with no strain is listed, but never drawn as a zero.
        assertEquals(List(7) { null }, chart[1].hardest)
        assertEquals(7, chart[1].elapsed)
    }
}

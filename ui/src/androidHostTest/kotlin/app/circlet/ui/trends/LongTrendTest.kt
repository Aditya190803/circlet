package app.circlet.ui.trends

import app.circlet.core.MetricKind
import app.circlet.core.TrendRange
import app.circlet.ui.design.niceTop
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LongTrendTest {
    private val today = LocalDate(2026, 12, 22)

    @Test
    fun aWeekAndAMonthKeepABarADay() {
        assertEquals(7, metricTrend(MetricKind.STEPS, TrendRange.WEEK, today) { 1.0 }.bars().size)
        assertEquals(30, metricTrend(MetricKind.STEPS, TrendRange.MONTH, today) { 1.0 }.bars().size)
    }

    @Test
    fun longerRangesAverageEqualRunsOfDays() {
        for (range in listOf(TrendRange.QUARTER, TrendRange.HALF_YEAR, TrendRange.YEAR)) {
            val bars = metricTrend(MetricKind.STEPS, range, today) { 1.0 }.bars()
            assertEquals(13, bars.size)
            assertEquals(today, bars.last().to)
        }
        val bars = metricTrend(MetricKind.STEPS, TrendRange.QUARTER, today) { if (it == today) 10.0 else if (it == today.minus(1, DateTimeUnit.DAY)) 20.0 else null }.bars()
        assertEquals(15.0, bars.last().value!!, 0.0)
        assertNull(bars.first().value)
    }

    @Test
    fun aStreakSurvivesATodayThatIsNotFinished() {
        fun days(vararg steps: Double?) = steps.reversed().mapIndexed { back, value -> DayPoint(today.minus(back, DateTimeUnit.DAY), value) }
        assertEquals(2, goalStreak(days(3.0, 9.0, 8.0, 1.0), 8.0, today))
        assertEquals(3, goalStreak(days(3.0, 9.0, 8.0, 8.0), 8.0, today))
        assertEquals(0, goalStreak(days(9.0, null, 1.0), 8.0, today))
    }

    @Test
    fun scalesEndOnARoundNumberAboveThePeak() {
        assertEquals(2_000.0, niceTop(1_412.0), 0.0)
        assertEquals(1_000.0, niceTop(1_000.0), 0.0)
        assertEquals(8.0, niceTop(6.3), 1e-9)
        assertEquals(1.0, niceTop(0.0), 0.0)
    }
}

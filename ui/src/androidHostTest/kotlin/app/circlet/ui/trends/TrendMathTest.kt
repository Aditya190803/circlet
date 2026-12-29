package app.circlet.ui.trends

import app.circlet.core.MetricKind
import app.circlet.core.PersonalRecord
import app.circlet.core.RecordKind
import app.circlet.core.TrendRange
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrendMathTest {
    private val today = LocalDate(2026, 10, 10)

    @Test
    fun monthGridStartsWithLeadingBlanksUnderTheRightWeekday() {
        // 1 October 2026 is a Thursday, so Monday to Wednesday are blank.
        val grid = monthGrid(YearMonth(2026, 10))
        assertEquals(3, grid.takeWhile { it == null }.size)
        assertEquals(LocalDate(2026, 10, 1), grid[3])
        assertEquals(DayOfWeek.THURSDAY, grid[3]!!.dayOfWeek)
    }

    @Test
    fun monthGridIsMondayFirstAndPadsTheLastWeek() {
        val grid = monthGrid(YearMonth(2026, 10))
        assertEquals(35, grid.size)
        assertEquals(0, grid.size % 7)
        assertEquals(31, grid.count { it != null })
        assertNull(grid.last())
        assertEquals(LocalDate(2026, 10, 31), grid[33])
    }

    @Test
    fun monthGridWithoutLeadingOrTrailingBlanksWhenWeeksFillExactly() {
        // 1 February 2027 is a Monday and the month has 28 days, so every cell is a day.
        val grid = monthGrid(YearMonth(2027, 2))
        assertEquals(28, grid.size)
        assertTrue(grid.none { it == null })
    }

    @Test
    fun february2026HasSixLeadingBlanksAndOneTrailingBlank() {
        // 1 February 2026 is a Sunday.
        val grid = monthGrid(YearMonth(2026, 2))
        assertEquals(6, grid.takeWhile { it == null }.size)
        assertEquals(35, grid.size)
        assertNull(grid.last())
    }

    @Test
    fun everyDayLandsInTheColumnOfItsWeekday() {
        monthGrid(YearMonth(2026, 2)).forEachIndexed { index, day ->
            if (day != null) assertEquals(DayOfWeek(index % 7 + 1), day.dayOfWeek)
        }
    }

    @Test
    fun weekStartIsTheMondayOfTheSameIsoWeek() {
        assertEquals(LocalDate(2026, 10, 5), currentWeekStart(today))
        assertEquals(LocalDate(2026, 9, 28), currentWeekStart(LocalDate(2026, 10, 4)))
        assertEquals(LocalDate(2026, 10, 5), currentWeekStart(LocalDate(2026, 10, 5)))
    }

    @Test
    fun averageIgnoresMissingDays() {
        assertEquals(2.0, listOf(1.0, null, 3.0).averageOrNull()!!, 1e-9)
    }

    @Test
    fun averageIsNullWhenNoDayHasAValue() {
        assertNull(listOf<Double?>(null, null).averageOrNull())
        assertNull(emptyList<Double?>().averageOrNull())
    }

    @Test
    fun missingDayIsNotCountedAsZero() {
        assertEquals(10.0, listOf(10.0, null).averageOrNull()!!, 1e-9)
        assertEquals(0.0, listOf(0.0, null).averageOrNull()!!, 1e-9)
    }

    @Test
    fun seriesStatsReportMinAverageMaxFromRealPoints() {
        val stats = seriesStats(listOf(4.0, null, 10.0, 7.0))
        assertEquals(4.0, stats.min!!, 1e-9)
        assertEquals(7.0, stats.average!!, 1e-9)
        assertEquals(10.0, stats.max!!, 1e-9)
    }

    @Test
    fun periodChangeComparesAveragesOfEqualPeriods() {
        val change = periodChange(current = listOf(10.0, null, 20.0), previous = listOf(5.0, 5.0))!!
        assertEquals(15.0, change.current, 1e-9)
        assertEquals(5.0, change.previous, 1e-9)
        assertEquals(10.0, change.delta, 1e-9)
        assertEquals(200.0, change.percent!!, 1e-9)
    }

    @Test
    fun periodChangeIsNullWhenEitherPeriodHasNoData() {
        assertNull(periodChange(current = listOf(10.0), previous = listOf(null, null)))
        assertNull(periodChange(current = listOf(null), previous = listOf(3.0)))
    }

    @Test
    fun periodChangePercentIsNullWhenPreviousIsZero() {
        val change = periodChange(current = listOf(4.0), previous = listOf(0.0))!!
        assertEquals(4.0, change.delta, 1e-9)
        assertNull(change.percent)
    }

    @Test
    fun weekWindowsAreSevenDaysEndingToday() {
        assertEquals(DayWindow(LocalDate(2026, 10, 4), today), currentWindow(TrendRange.WEEK, today))
        assertEquals(DayWindow(LocalDate(2026, 9, 27), LocalDate(2026, 10, 3)), previousWindow(TrendRange.WEEK, today))
    }

    @Test
    fun monthWindowsAreThirtyDaysEndingToday() {
        assertEquals(DayWindow(LocalDate(2026, 9, 11), today), currentWindow(TrendRange.MONTH, today))
        assertEquals(DayWindow(LocalDate(2026, 8, 12), LocalDate(2026, 9, 10)), previousWindow(TrendRange.MONTH, today))
    }

    @Test
    fun cannotNavigateToAWeekAfterThisOne() {
        assertFalse(canShowWeekAfter(LocalDate(2026, 10, 5), today))
        assertTrue(canShowWeekAfter(LocalDate(2026, 9, 28), today))
    }

    @Test
    fun shiftingWeekForwardStopsAtTheCurrentWeek() {
        assertEquals(LocalDate(2026, 10, 5), shiftWeek(LocalDate(2026, 10, 5), 1, today))
        assertEquals(LocalDate(2026, 10, 5), shiftWeek(LocalDate(2026, 9, 28), 1, today))
    }

    @Test
    fun shiftingWeekBackwardGoesToThePreviousMonday() {
        assertEquals(LocalDate(2026, 9, 21), shiftWeek(LocalDate(2026, 9, 28), -1, today))
    }

    @Test
    fun shiftingWeekFromAMidWeekDateSnapsToItsMonday() {
        // 25 September 2026 is a Friday, so it sits in the week of Monday 21 September; one week back is 14 September.
        assertEquals(LocalDate(2026, 9, 14), shiftWeek(LocalDate(2026, 9, 25), -1, today))
    }

    @Test
    fun monthNavigationStopsAtTheCurrentMonth() {
        assertFalse(canShowMonthAfter(YearMonth(2026, 10), today))
        assertTrue(canShowMonthAfter(YearMonth(2026, 9), today))
        assertEquals(YearMonth(2026, 10), shiftMonth(YearMonth(2026, 9), 3, today))
        assertEquals(YearMonth(2026, 7), shiftMonth(YearMonth(2026, 10), -3, today))
    }

    @Test
    fun calendarRingsFillStrainOverItsScaleAndScoresOverAHundred() {
        assertEquals(0.5f, calendarFraction(MetricKind.STRAIN, 10.5), 1e-6f)
        assertEquals(0.64f, calendarFraction(MetricKind.RECOVERY, 64.0), 1e-6f)
        assertEquals(1f, calendarFraction(MetricKind.SLEEP_PERFORMANCE, 130.0), 1e-6f)
        assertEquals(0f, calendarFraction(MetricKind.STRAIN, -1.0), 1e-6f)
    }

    @Test
    fun monthTallySkipsUnscoredDaysAndSplitsRecoveryBandsLikeTheDial() {
        val tally = monthTally(
            mapOf(
                today.minus(4, DateTimeUnit.DAY) to 80.0,
                today.minus(3, DateTimeUnit.DAY) to 66.6,
                today.minus(2, DateTimeUnit.DAY) to 34.0,
                today.minus(1, DateTimeUnit.DAY) to 33.4,
                today to null,
            ),
        )
        assertEquals(4, tally.scored)
        assertEquals(53.5, tally.average!!, 1e-9)
        assertEquals(2, tally.green)
        assertEquals(1, tally.yellow)
        assertEquals(1, tally.red)
    }

    @Test
    fun monthTallyWithoutScoresHasNoAverage() {
        val tally = monthTally(mapOf(today to null))
        assertEquals(0, tally.scored)
        assertNull(tally.average)
    }

    @Test
    fun everyMetricIsListedOnceWithTheThreeScoresFirst() {
        assertEquals(MetricKind.entries.toSet(), METRICS_BY_WEIGHT.toSet())
        assertEquals(MetricKind.entries.size, METRICS_BY_WEIGHT.size)
        assertEquals(CALENDAR_KINDS, METRICS_BY_WEIGHT.take(3))
    }

    @Test
    fun everyKindOfRecordIsKeptWithRecoveryFirst() {
        val records = RecordKind.entries.map { PersonalRecord(it, 1.0, today, null) }
        val groups = groupRecords(records)
        assertEquals(RecordKind.entries.toSet(), groups.map { it.kind }.toSet())
        assertEquals(RecordKind.HIGHEST_RECOVERY, groups.first().kind)
    }
}

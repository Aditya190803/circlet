package app.circlet.ui.trends

import app.circlet.core.MetricKind
import app.circlet.core.PersonalRecord
import app.circlet.core.RecordKind
import app.circlet.core.TrendRange
import app.circlet.core.toIsoWeekStart
import app.circlet.ui.design.RECOVERY_HIGH_FROM
import app.circlet.ui.design.RECOVERY_MID_FROM
import kotlin.math.roundToInt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.onDay
import kotlinx.datetime.plus
import kotlinx.datetime.yearMonth

/**
 * The cells of a month calendar, Monday first. Null entries are blanks: leading blanks
 * line day 1 up under its weekday, trailing blanks complete the last week.
 */
fun monthGrid(month: YearMonth): List<LocalDate?> {
    val leading = month.firstDay.dayOfWeek.isoDayNumber - DayOfWeek.MONDAY.isoDayNumber
    val days: List<LocalDate?> = (1..month.numberOfDays).map { month.onDay(it) }
    val used = leading + days.size
    val trailing = (WEEK_LENGTH - used % WEEK_LENGTH) % WEEK_LENGTH
    return List(leading) { null } + days + List(trailing) { null }
}

/** The metrics the month calendar can colour its days by, the default first. */
val CALENDAR_KINDS = listOf(MetricKind.RECOVERY, MetricKind.SLEEP_PERFORMANCE, MetricKind.STRAIN)

/** Every metric in the order lists show them: the three scores, what drives them, the day's activity, then the finer readings. */
val METRICS_BY_WEIGHT = listOf(
    MetricKind.RECOVERY, MetricKind.SLEEP_PERFORMANCE, MetricKind.STRAIN,
    MetricKind.HRV, MetricKind.RESTING_HEART_RATE, MetricKind.SLEEP_DURATION, MetricKind.SLEEP_DEBT,
    MetricKind.STEPS, MetricKind.STRESS, MetricKind.CALORIES, MetricKind.VO2_MAX,
    MetricKind.SLEEP_CONSISTENCY, MetricKind.SLEEP_EFFICIENCY, MetricKind.SLEEP_NEED,
    MetricKind.RESPIRATORY_RATE, MetricKind.SKIN_TEMPERATURE,
)

private val RECORDS_BY_WEIGHT = listOf(
    RecordKind.HIGHEST_RECOVERY, RecordKind.LONGEST_SLEEP, RecordKind.HIGHEST_STRAIN,
    RecordKind.HIGHEST_HRV, RecordKind.LOWEST_RESTING_HEART_RATE, RecordKind.MOST_STEPS,
    RecordKind.LONGEST_ACTIVITY, RecordKind.HIGHEST_HEART_RATE,
)

private const val STRAIN_TOP = 21.0
private const val PERCENT_TOP = 100.0

/** How full a calendar ring is for [value]: percentages over 100, strain over its 0-21 scale. */
fun calendarFraction(kind: MetricKind, value: Double): Float {
    val top = if (kind == MetricKind.STRAIN) STRAIN_TOP else PERCENT_TOP
    return (value / top).toFloat().coerceIn(0f, 1f)
}

/**
 * A month at a glance. [scored] counts days with a value; [green], [yellow] and [red] split
 * them into the recovery bands and are only meaningful for [MetricKind.RECOVERY].
 */
data class MonthTally(val scored: Int, val average: Double?, val green: Int, val yellow: Int, val red: Int)

fun monthTally(values: Map<LocalDate, Double?>): MonthTally {
    val scores = values.values.filterNotNull()
    val rounded = scores.map { it.roundToInt() }
    return MonthTally(
        scored = scores.size,
        average = scores.takeIf { it.isNotEmpty() }?.average(),
        green = rounded.count { it >= RECOVERY_HIGH_FROM },
        yellow = rounded.count { it in RECOVERY_MID_FROM until RECOVERY_HIGH_FROM },
        red = rounded.count { it < RECOVERY_MID_FROM },
    )
}

/** The mean of the days that have a value. Missing days are skipped, not counted as zero. Null when none do. */
fun List<Double?>.averageOrNull(): Double? {
    val present = filterNotNull()
    return if (present.isEmpty()) null else present.average()
}

data class SeriesStats(val min: Double?, val average: Double?, val max: Double?)

fun seriesStats(values: List<Double?>): SeriesStats {
    val present = values.filterNotNull()
    return SeriesStats(present.minOrNull(), values.averageOrNull(), present.maxOrNull())
}

/** Current period against the previous equal period. Both averages are real, or there is no change. */
data class PeriodChange(val current: Double, val previous: Double) {
    val delta: Double get() = current - previous

    /** Null when the previous average is zero, because a relative change is undefined there. */
    val percent: Double? get() = if (previous == 0.0) null else delta / previous * 100.0
}

fun periodChange(current: List<Double?>, previous: List<Double?>): PeriodChange? {
    val now = current.averageOrNull() ?: return null
    val before = previous.averageOrNull() ?: return null
    return PeriodChange(now, before)
}

/** The inclusive local dates a trend covers. [from] and [to] are both days. */
data class DayWindow(val from: LocalDate, val to: LocalDate)

fun currentWindow(range: TrendRange, today: LocalDate): DayWindow =
    DayWindow(today.minus(range.days - 1L, DateTimeUnit.DAY), today)

/** The equal period immediately before [currentWindow]. */
fun previousWindow(range: TrendRange, today: LocalDate): DayWindow =
    DayWindow(today.minus(2L * range.days - 1, DateTimeUnit.DAY), today.minus(range.days.toLong(), DateTimeUnit.DAY))

/** The Monday of the week containing [today]. Nothing after it can be shown. */
fun currentWeekStart(today: LocalDate): LocalDate = today.toIsoWeekStart()

fun canShowWeekAfter(weekStart: LocalDate, today: LocalDate): Boolean =
    weekStart.toIsoWeekStart() < currentWeekStart(today)

/** Moves [weekStart] by whole weeks and stops at the current week. */
fun shiftWeek(weekStart: LocalDate, weeks: Long, today: LocalDate): LocalDate =
    minOf(weekStart.toIsoWeekStart().plus(weeks, DateTimeUnit.WEEK), currentWeekStart(today))

/** Moves [month] by whole months and stops at the month containing [today]. */
fun shiftMonth(month: YearMonth, months: Long, today: LocalDate): YearMonth =
    minOf(month.plus(months, DateTimeUnit.MONTH), today.yearMonth)

fun canShowMonthAfter(month: YearMonth, today: LocalDate): Boolean = month < today.yearMonth

/** Every date in [window], oldest first. */
fun DayWindow.dates(): List<LocalDate> = generateSequence(from) { it.plus(1, DateTimeUnit.DAY) }
    .takeWhile { it <= to }
    .toList()

/** One day on a trend line. [value] is null when the day has no reading. */
data class DayPoint(val date: LocalDate, val value: Double?)

/** A metric over the current window, with its min, average and max and the change against the previous period. */
data class MetricTrend(
    val kind: MetricKind,
    val range: TrendRange,
    val window: DayWindow,
    val points: List<DayPoint>,
    val stats: SeriesStats,
    val change: PeriodChange?,
)

/**
 * Builds a [MetricTrend] from [valueOn], which returns the real reading for a date or null when
 * the day has none. The previous period is read the same way, so gaps stay gaps on both sides.
 */
fun metricTrend(
    kind: MetricKind,
    range: TrendRange,
    today: LocalDate,
    valueOn: (LocalDate) -> Double?,
): MetricTrend {
    val current = currentWindow(range, today)
    val previous = previousWindow(range, today)
    val points = current.dates().map { DayPoint(it, valueOn(it)) }
    val change = periodChange(
        current = points.map { it.value },
        previous = previous.dates().map(valueOn),
    )
    return MetricTrend(kind, range, current, points, seriesStats(points.map { it.value }), change)
}

/** The longest ranges are drawn as this many bars, each the average of the days it covers. */
private const val LONG_BARS = 13

/** One bar of a trend chart: a day, or a run of days averaged. */
data class TrendBar(val from: LocalDate, val to: LocalDate, val value: Double?)

/** A week or a month keeps a bar a day. Longer ranges average equal runs of days, so the chart stays readable. */
fun MetricTrend.bars(): List<TrendBar> {
    val run = if (range.days <= TrendRange.MONTH.days) 1 else range.days / LONG_BARS
    return points.chunked(run).map { days -> TrendBar(days.first().date, days.last().date, days.map { it.value }.averageOrNull()) }
}

/** How many days in a row, up to the newest, reached [goal]. Today does not break a run it has not finished. */
fun goalStreak(points: List<DayPoint>, goal: Double, today: LocalDate): Int {
    val past = points.sortedByDescending { it.date }.dropWhile { it.date == today && (it.value ?: 0.0) < goal }
    return past.takeWhile { (it.value ?: 0.0) >= goal }.size
}

/** Records under their kind, in [RecordKind] order. Kinds with no record are left out. */
data class RecordGroup(val kind: RecordKind, val records: List<PersonalRecord>)

fun groupRecords(records: List<PersonalRecord>): List<RecordGroup> {
    val byKind = records.groupBy { it.kind }
    return RECORDS_BY_WEIGHT.mapNotNull { kind -> byKind[kind]?.let { RecordGroup(kind, it) } }
}

private const val WEEK_LENGTH = 7

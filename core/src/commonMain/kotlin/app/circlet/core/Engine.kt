package app.circlet.core

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/**
 * Everything required to compute one local day.
 *
 * [samples] run from 18:00 local on the day before [date] through the last
 * instant of [date], in [zone]. [history] is older than [date], oldest first, and does not
 * include [date]. It is the previous 60 days when at least 14 of them carry a recovery score,
 * and older days as well when the recent window is sparser than that, so an imported history
 * still seeds the baseline. [manualActivities] are workouts
 * the user logged or edited; the result must keep their identity.
 * [now] is the instant the caller considers current. The engine does not read a clock.
 * [phoneSteps] are this phone's step-counter readings for [date], preceded by the last reading of
 * the day before when there is one; empty when the phone does not count steps.
 */
data class DayInput(
    val date: LocalDate,
    val zone: TimeZone,
    val samples: List<Sample>,
    val profile: Profile,
    val history: List<DaySummary>,
    val manualActivities: List<Activity>,
    val now: Instant,
    val phoneSteps: List<StepReading> = emptyList(),
    val sleepEdit: SleepEdit? = null,
)

/**
 * Computes one [DaySummary] from a [DayInput].
 *
 * [algorithmVersion] increments when the maths changes. Storage recomputes a
 * stored day whose version does not match, lazily, the next time that day is
 * read or new samples land on it.
 */
interface DayEngine {
    val algorithmVersion: Int

    fun computeDay(input: DayInput): DaySummary
}

/**
 * Trends, records, the weekly recap, journal correlations, and the sleep-coach bedtime.
 *
 * Every function is pure: it reads only its arguments and returns the core types.
 * [days] are in ascending date order.
 */
interface InsightEngine {
    fun trend(days: List<DaySummary>, metric: MetricKind): List<TrendPoint>

    fun records(days: List<DaySummary>): List<PersonalRecord>

    /** [days] are the seven local days that start on [weekStart], oldest first. */
    fun weeklyRecap(weekStart: LocalDate, days: List<DaySummary>): WeeklyRecap

    /**
     * One row per tag and [CorrelationMetric].
     * [tags] is the catalogue. [entries] are the days the user filled in.
     */
    fun correlations(
        days: List<DaySummary>,
        tags: List<JournalTag>,
        entries: List<JournalEntry>,
    ): List<TagCorrelation>

    /**
     * When to be in bed to meet tonight's sleep need, or null when the need
     * cannot be known from [history]. [history] is oldest first and may include today.
     */
    fun recommendedBedtime(history: List<DaySummary>, zone: TimeZone, now: Instant): Instant?

    /**
     * [day] split into [HALF_HOURS_PER_DAY] slots, for a metric in [HALF_HOUR_KINDS]. Null is a slot with no reading.
     * Steps and calories are the amount inside the slot and never add up to more than the day's own total.
     * Strain is the score reached by the end of the slot and ends on the day's own score. Stress is the slot's average.
     * [history] is older than [day] and only strain reads it. Only steps read [phoneSteps], in the form [DayInput] takes.
     */
    fun halfHours(
        metric: MetricKind,
        day: DaySummary,
        history: List<DaySummary>,
        profile: Profile,
        phoneSteps: List<StepReading>,
        zone: TimeZone,
    ): List<Double?>

    /** Circlet Age on [today] from the [HEALTHSPAN_LOOKBACK_DAYS] before it. [days] may have gaps. */
    fun healthspan(days: List<DaySummary>, profile: Profile, today: LocalDate): Healthspan
}

package app.circlet.analytics.insight

import app.circlet.analytics.healthspan.HealthspanEngine
import app.circlet.core.Healthspan
import app.circlet.core.Profile
import app.circlet.analytics.support.median
import app.circlet.core.DaySummary
import app.circlet.core.HALF_HOURS_PER_DAY
import app.circlet.core.InsightEngine
import app.circlet.core.JournalEntry
import app.circlet.core.JournalTag
import app.circlet.core.MetricKind
import app.circlet.core.PersonalRecord
import app.circlet.core.StepReading
import app.circlet.core.TagCorrelation
import app.circlet.core.SLEEP_DEBT_WINDOW_DAYS
import app.circlet.core.sleepDebtForRange
import app.circlet.core.stressByHalfHour
import app.circlet.core.TrendPoint
import app.circlet.core.WeeklyRecap
import kotlin.math.roundToInt
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

// The insight surface the rest of the app calls.
// Bedtime is OpenStrap human/coaching.dart: time in bed is need divided by
// the user's own efficiency, backed off from the observed wake. Wake and
// efficiency come from main sleeps in [history]. A missing need, efficiency,
// or wake is absent — 07:00 and 90% are not filled in.
// Correlations are the coaching.dart mean difference (one row per catalogue
// tag and outcome). associations.dart's 84-day block scan is a different
// question than the two-day mean the core contract publishes.

class CircletInsight : InsightEngine {
    override fun trend(days: List<DaySummary>, metric: MetricKind): List<TrendPoint> =
        days.sortedBy { it.date }.map { day ->
            val summary = if (metric == MetricKind.SLEEP_DEBT) {
                day.copy(sleepDebt = sleepDebtForRange(days, day.date.minus(SLEEP_DEBT_WINDOW_DAYS - 1, DateTimeUnit.DAY), day.date))
            } else day
            TrendPoint(day.date, metricValue(summary, metric))
        }

    override fun records(days: List<DaySummary>): List<PersonalRecord> =
        app.circlet.analytics.insight.records(days)

    override fun weeklyRecap(weekStart: LocalDate, days: List<DaySummary>): WeeklyRecap =
        app.circlet.analytics.insight.weeklyRecap(days, weekStart)

    override fun correlations(
        days: List<DaySummary>,
        tags: List<JournalTag>,
        entries: List<JournalEntry>,
    ): List<TagCorrelation> = tagCorrelations(days, entries, tags)

    override fun recommendedBedtime(history: List<DaySummary>, zone: TimeZone, now: Instant): Instant? {
        val today = now.toLocalDateTime(zone).date
        val known = history.filter { it.date <= today }
        val need = known.filter { it.sleepNeed.duration.present }.maxByOrNull { it.date }
            ?.sleepNeed?.duration?.value ?: return null
        val efficiency = median(known.mapNotNull { it.sleep.value?.efficiency?.value?.toDouble() }) ?: return null
        val wakes = known.mapNotNull { day ->
            val end = day.sleep.value?.end ?: return@mapNotNull null
            val local = end.toLocalDateTime(zone)
            local.hour * 60 + local.minute
        }
        val wakeMin = median(wakes.map { it.toDouble() }) ?: return null
        val wakeMinute = wakeMin.roundToInt().coerceIn(0, 24 * 60 - 1)
        val localNow = now.toLocalDateTime(zone)
        val nowMin = localNow.hour * 60 + localNow.minute + localNow.second / 60.0
        val wakeDate = if (nowMin >= wakeMinute) localNow.date.plus(1, DateTimeUnit.DAY) else localNow.date
        return app.circlet.analytics.insight.recommendedBedtime(need, efficiency, zone, wakeDate, wakeMinute)
    }

    override fun halfHours(
        metric: MetricKind,
        day: DaySummary,
        history: List<DaySummary>,
        profile: Profile,
        phoneSteps: List<StepReading>,
        zone: TimeZone,
    ): List<Double?> = when (metric) {
        MetricKind.STEPS -> stepsByHalfHour(day, phoneSteps, zone)
        MetricKind.CALORIES -> caloriesByHalfHour(day, profile)
        MetricKind.STRAIN -> strainByHalfHour(day, history, profile)
        MetricKind.STRESS -> stressByHalfHour(day.stress.timeline, day.date.atStartOfDayIn(zone))
        else -> null
    } ?: List(HALF_HOURS_PER_DAY) { null }

    override fun healthspan(days: List<DaySummary>, profile: Profile, today: LocalDate): Healthspan =
        HealthspanEngine.compute(days, profile, today)
}

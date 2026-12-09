package app.circlet.analytics.healthspan

import app.circlet.core.AbsentReason
import app.circlet.core.DaySummary
import app.circlet.core.Healthspan
import app.circlet.core.HealthspanContributor
import app.circlet.core.HealthspanFactor
import app.circlet.core.HealthspanPoint
import app.circlet.core.Profile
import app.circlet.core.Sex
import app.circlet.core.Sport
import kotlin.math.exp
import kotlin.math.ln
import kotlin.time.Duration
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.yearsUntil

/**
 * Circlet Age and Pace of Aging, after "The WHOOP Healthspan Feature" white paper (WHOOP, revised 4 Sep 2025).
 *
 * Each factor's six-month mean is set against a health target, turned into a hazard ratio from the study the
 * paper cites for it, and into years as 10 · ln(HR) (all-cause mortality rises about 10% per year of age).
 * The age is the calendar age plus the years of every factor that has data. Pace of Aging projects the
 * 30-day means over the next six months: pace = 1 + (years₃₀ − years₁₈₂) / 0.5, held to −1…3.
 *
 * The paper gives targets but not its curves or its overlap corrections, so the slopes here are fitted to
 * the cited studies and to values WHOOP showed one member for the same inputs.
 */
object HealthspanEngine {
    const val SIX_MONTHS = 182
    const val THIRTY_DAYS = 30
    const val DAYS_NEEDED = 21
    private const val SETTLED_DAYS = 90
    const val HISTORY_WEEKS = 12
    private const val MIN_READINGS = 3
    private const val MIN_WEEKLY_DAYS = 7

    /**
     * [days] may be in any order and may have gaps. The windows end the day before [today],
     * so a part-day never counts.
     */
    fun compute(days: List<DaySummary>, profile: Profile, today: LocalDate): Healthspan {
        val byDate = days.associateBy { it.date }
        val end = today.minus(1, DateTimeUnit.DAY)
        val chronological = chronologicalAge(profile, today)
        val six = window(byDate, end, SIX_MONTHS)
        val thirty = window(byDate, end, THIRTY_DAYS)
        val tracked = six.count(::worn)
        val contributors = if (chronological == null) emptyList() else contributors(six, thirty, chronological, profile)
        val ready = chronological != null && chronological >= 18.0 && tracked >= DAYS_NEEDED
        val age = if (ready) chronological!! + contributors.sumOf { it.years ?: 0.0 } else null
        return Healthspan(
            date = today,
            chronologicalAge = chronological,
            age = age,
            pace = if (ready) pace(six, thirty, chronological!!, profile.sex) else null,
            contributors = contributors,
            trackedDays = tracked,
            daysNeeded = DAYS_NEEDED,
            calibrating = tracked < SETTLED_DAYS,
            history = if (ready) history(byDate, profile, today) else emptyList(),
            absentReason = if (ready) null else AbsentReason.CALIBRATING,
        )
    }

    private fun history(byDate: Map<LocalDate, DaySummary>, profile: Profile, today: LocalDate): List<HealthspanPoint> {
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val lastSunday = yesterday.minus(yesterday.dayOfWeek.isoDayNumber % 7, DateTimeUnit.DAY)
        return (HISTORY_WEEKS - 1 downTo 0).mapNotNull { weeksBack ->
            val sunday = lastSunday.minus(weeksBack, DateTimeUnit.WEEK)
            val chronological = chronologicalAge(profile, sunday.plus(1, DateTimeUnit.DAY)) ?: return@mapNotNull null
            val six = window(byDate, sunday, SIX_MONTHS)
            if (six.count(::worn) < DAYS_NEEDED) return@mapNotNull null
            val thirty = window(byDate, sunday, THIRTY_DAYS)
            val years = contributors(six, thirty, chronological, profile).sumOf { it.years ?: 0.0 }
            HealthspanPoint(sunday, chronological, chronological + years, pace(six, thirty, chronological, profile.sex))
        }
    }

    private fun window(byDate: Map<LocalDate, DaySummary>, end: LocalDate, length: Int): List<DaySummary> =
        (length - 1 downTo 0).mapNotNull { byDate[end.minus(it, DateTimeUnit.DAY)] }

    /** Lean mass is one entered figure, so it stands for both windows. */
    private fun contributors(six: List<DaySummary>, thirty: List<DaySummary>, age: Double, profile: Profile): List<HealthspanContributor> =
        HealthspanFactor.entries.map { factor ->
            val entered = profile.leanMassPercent.takeIf { factor == HealthspanFactor.LEAN_BODY_MASS }
            val sixMonth = entered ?: mean(factor, six)
            HealthspanContributor(
                factor = factor,
                sixMonth = sixMonth,
                thirtyDay = entered ?: mean(factor, thirty),
                target = HealthspanCurves.target(factor, age, profile.sex),
                years = sixMonth?.let { HealthspanCurves.years(factor, it, age, profile.sex) },
                lowerIsBetter = factor == HealthspanFactor.RESTING_HEART_RATE,
            )
        }

    /** Compared only over the factors both windows have, so a new data source does not read as ageing. */
    private fun pace(six: List<DaySummary>, thirty: List<DaySummary>, age: Double, sex: Sex): Double? {
        if (thirty.count(::worn) < MIN_WEEKLY_DAYS * 2) return null
        var recent = 0.0
        var settled = 0.0
        for (factor in HealthspanFactor.entries) {
            val long = mean(factor, six) ?: continue
            val short = mean(factor, thirty) ?: continue
            val shortYears = HealthspanCurves.years(factor, short, age, sex) ?: continue
            val longYears = HealthspanCurves.years(factor, long, age, sex) ?: continue
            recent += shortYears
            settled += longYears
        }
        return (1.0 + (recent - settled) / 0.5).coerceIn(-1.0, 3.0)
    }

    internal fun mean(factor: HealthspanFactor, days: List<DaySummary>): Double? = when (factor) {
        HealthspanFactor.SLEEP_CONSISTENCY -> average(days.mapNotNull { it.sleepConsistency.index.value })
        HealthspanFactor.HOURS_OF_SLEEP -> average(days.mapNotNull { day -> day.sleep.value?.timeAsleep?.hours() })
        HealthspanFactor.ZONES_1_3 -> weekly(days) { day -> day.activities.sumOf { it.zoneMinutes.minutes.subList(1, 4).sum() }.toDouble() }
        HealthspanFactor.ZONES_4_5 -> weekly(days) { day -> day.activities.sumOf { it.zoneMinutes.minutes.subList(4, 6).sum() }.toDouble() }
        HealthspanFactor.STRENGTH -> weekly(days) { day ->
            day.activities.filter { it.sport in STRENGTH_SPORTS }
                .sumOf { (it.end - it.start).inWholeMinutes - it.pausedSeconds / 60 }.toDouble()
        }
        HealthspanFactor.STEPS -> average(days.mapNotNull { it.steps.count.value?.toDouble() })
        HealthspanFactor.VO2_MAX -> average(days.mapNotNull { it.vo2Max.mlPerKgMin.value })
        HealthspanFactor.RESTING_HEART_RATE -> average(days.mapNotNull { it.heart.resting.bpm.value?.toDouble() })
        HealthspanFactor.LEAN_BODY_MASS -> null
    }

    private fun average(values: List<Double>): Double? = if (values.size >= MIN_READINGS) values.average() else null

    /** Minutes per week over the days the strap was worn, so days off the wrist do not dilute the rate. */
    private fun weekly(days: List<DaySummary>, minutes: (DaySummary) -> Double): Double? {
        val worn = days.filter(::worn)
        if (worn.size < MIN_WEEKLY_DAYS) return null
        return worn.sumOf(minutes) / worn.size * 7.0
    }

    private fun worn(day: DaySummary): Boolean =
        day.sleep.value != null || day.heart.resting.bpm.value != null || day.strain.score.value != null

    private fun Duration.hours(): Double = inWholeMinutes / 60.0

    private fun chronologicalAge(profile: Profile, on: LocalDate): Double? {
        val birth = profile.birthDate ?: return profile.ageYears?.toDouble()
        if (on < birth) return null
        val whole = birth.yearsUntil(on)
        val since = birth.plus(whole, DateTimeUnit.YEAR)
        return whole + since.daysUntil(on) / since.daysUntil(since.plus(1, DateTimeUnit.YEAR)).toDouble()
    }

    /** The paper's list of strength activities, as far as Circlet's sports cover it. */
    private val STRENGTH_SPORTS = setOf(Sport.STRENGTH, Sport.HIIT, Sport.YOGA, Sport.PILATES, Sport.RUCKING)
}

/** Targets and the years each factor adds or takes away. Positive years make the age older. */
object HealthspanCurves {
    /** Fig. 4 of the paper: minimum VO2max at ages 20, 25 … 100. */
    private val VO2_FEMALE = doubleArrayOf(40.0, 40.0, 38.0, 36.0, 34.0, 32.0, 30.0, 29.0, 27.0, 26.0, 25.0, 23.0, 22.0, 21.0, 20.0, 19.0, 18.0)
    private val VO2_MALE = doubleArrayOf(46.0, 46.0, 44.0, 42.0, 40.0, 37.0, 36.0, 34.0, 32.0, 30.0, 29.0, 27.0, 26.0, 25.0, 23.0, 22.0, 21.0)

    /** Itani 2017: short sleep HR 1.12 per hour under 7. */
    private val SHORT_SLEEP_PER_HOUR = 10 * ln(1.12)

    fun target(factor: HealthspanFactor, age: Double, sex: Sex): Double? = when (factor) {
        HealthspanFactor.SLEEP_CONSISTENCY -> 70.0
        HealthspanFactor.HOURS_OF_SLEEP -> 7.0
        HealthspanFactor.ZONES_1_3 -> byAge(age, 100.0, 70.0)
        HealthspanFactor.ZONES_4_5 -> byAge(age, 10.0, 7.0)
        HealthspanFactor.STRENGTH -> 40.0
        HealthspanFactor.STEPS -> if (age < 60) 8_000.0 else 5_600.0
        HealthspanFactor.VO2_MAX -> bySex(sex, vo2(VO2_FEMALE, age), vo2(VO2_MALE, age))
        HealthspanFactor.RESTING_HEART_RATE -> bySex(sex, 64.0, 60.0)
        HealthspanFactor.LEAN_BODY_MASS -> bySex(sex, byAge(age, 67.0, 62.0), byAge(age, 80.0, 75.0))
    }

    fun years(factor: HealthspanFactor, value: Double, age: Double, sex: Sex): Double? {
        val target = target(factor, age, sex) ?: return null
        return when (factor) {
            // Windred 2024: the most regular fifth had 20–48% lower mortality than the least regular.
            HealthspanFactor.SLEEP_CONSISTENCY -> 0.09 * (target - value.coerceIn(40.0, 100.0))
            HealthspanFactor.HOURS_OF_SLEEP -> when {
                value < 7.0 -> SHORT_SLEEP_PER_HOUR * (7.0 - value.coerceAtLeast(4.0))
                value <= 9.0 -> -0.3 * (value - 7.0).coerceAtMost(1.0)
                else -> 0.0
            }
            // Lee 2022 and Ahmadi 2022: risk falls steeply with the first minutes and flattens by 600 and 120.
            HealthspanFactor.ZONES_1_3 -> activity(value.coerceAtMost(600.0), target, 0.375, 150.0)
            HealthspanFactor.ZONES_4_5 -> activity(value.coerceAtMost(120.0), target, 0.25, 15.0)
            // Momma 2022: benefit from 40 minutes, none added past 2 hours.
            HealthspanFactor.STRENGTH -> if (value < target) 1.5 * (target - value) / target
            else -1.0 * (value.coerceAtMost(120.0) - target) / 80.0
            // Paluch 2022: steep below the target, modest gains above it up to 16,000.
            HealthspanFactor.STEPS -> if (value < target) 0.69 * (target - value.coerceAtLeast(1_000.0)) / 1_000.0
            else -0.185 * (value.coerceAtMost(16_000.0) - target) / 1_000.0
            // Kodama 2009: 13% lower mortality per MET (3.5 ml/kg/min).
            HealthspanFactor.VO2_MAX -> if (value < target) 0.25 * (target - value).coerceAtMost(20.0)
            else -0.15 * (value - target).coerceAtMost(20.0)
            // Zhang 2016: 9% higher mortality per 10 bpm.
            HealthspanFactor.RESTING_HEART_RATE -> 0.117 * (value.coerceIn(40.0, 100.0) - target)
            // Jayedi 2022: 11% higher mortality per 10 points of body fat. Above the target, only a small reduction.
            HealthspanFactor.LEAN_BODY_MASS -> if (value < target) ln(1.11) * (target - value.coerceAtLeast(40.0))
            else -0.03 * (value - target).coerceAtMost(15.0)
        }
    }

    /** Years from weekly minutes against a target, on a hazard curve that saturates at a [reduction] after a few [scale]s. */
    private fun activity(minutes: Double, target: Double, reduction: Double, scale: Double): Double {
        fun hazard(m: Double) = 1.0 - reduction * (1.0 - exp(-m / scale))
        return 10 * ln(hazard(minutes) / hazard(target))
    }

    /** The paper lowers zone and lean-mass targets with age; this holds them until 40 and reaches the lower figure at 80. */
    private fun byAge(age: Double, young: Double, old: Double): Double =
        young + (old - young) * ((age - 40.0) / 40.0).coerceIn(0.0, 1.0)

    private fun vo2(table: DoubleArray, age: Double): Double {
        val position = ((age - 20.0) / 5.0).coerceIn(0.0, table.size - 1.0)
        val low = position.toInt().coerceAtMost(table.size - 2)
        return table[low] + (table[low + 1] - table[low]) * (position - low)
    }

    private fun bySex(sex: Sex, female: Double, male: Double): Double = when (sex) {
        Sex.FEMALE -> female
        Sex.MALE -> male
        Sex.UNSPECIFIED -> (female + male) / 2
    }
}

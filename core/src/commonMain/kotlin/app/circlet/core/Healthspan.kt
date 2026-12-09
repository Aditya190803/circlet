package app.circlet.core

import kotlinx.datetime.LocalDate

/** Days of history Healthspan reads: six months, plus twelve weeks for its weekly history. */
const val HEALTHSPAN_LOOKBACK_DAYS = 182 + 12 * 7

/** The three groups the Healthspan screen shows its contributors in. */
enum class HealthspanDomain { SLEEP, STRAIN, FITNESS }

/**
 * One input to Circlet Age, with the unit its values are in.
 * Weekly factors are minutes per week; steps are a daily mean.
 */
enum class HealthspanFactor(val domain: HealthspanDomain, val unit: String) {
    SLEEP_CONSISTENCY(HealthspanDomain.SLEEP, "%"),
    HOURS_OF_SLEEP(HealthspanDomain.SLEEP, "h"),
    ZONES_1_3(HealthspanDomain.STRAIN, "min/wk"),
    ZONES_4_5(HealthspanDomain.STRAIN, "min/wk"),
    STRENGTH(HealthspanDomain.STRAIN, "min/wk"),
    STEPS(HealthspanDomain.STRAIN, "steps"),
    VO2_MAX(HealthspanDomain.FITNESS, "ml/kg/min"),
    RESTING_HEART_RATE(HealthspanDomain.FITNESS, "bpm"),
    LEAN_BODY_MASS(HealthspanDomain.FITNESS, "%"),
}

/**
 * A factor's six-month and 30-day means, the value that adds no years, and the years the six-month mean adds.
 * [sixMonth] and [years] are null when there is too little data; [target] is null when the profile cannot set one.
 * [lowerIsBetter] is true for resting heart rate.
 */
data class HealthspanContributor(
    val factor: HealthspanFactor,
    val sixMonth: Double?,
    val thirtyDay: Double?,
    val target: Double?,
    val years: Double?,
    val lowerIsBetter: Boolean = false,
)

/** Circlet Age and Pace of Aging as they stood on [date]. */
data class HealthspanPoint(
    val date: LocalDate,
    val chronologicalAge: Double,
    val age: Double,
    val pace: Double?,
)

/**
 * An effective age from sleep, activity and fitness, after WHOOP's published Healthspan method.
 * [age] is null until [trackedDays] reaches [daysNeeded], or when [absentReason] says the profile lacks an age.
 * [pace] runs from −1 to 3: 1 means the last 30 days keep the age moving with the calendar.
 * [calibrating] is true while there are fewer than six months of data behind the age.
 * [history] holds one point per week, oldest first.
 */
data class Healthspan(
    val date: LocalDate,
    val chronologicalAge: Double?,
    val age: Double?,
    val pace: Double?,
    val contributors: List<HealthspanContributor>,
    val trackedDays: Int,
    val daysNeeded: Int,
    val calibrating: Boolean,
    val history: List<HealthspanPoint>,
    val absentReason: AbsentReason? = null,
)

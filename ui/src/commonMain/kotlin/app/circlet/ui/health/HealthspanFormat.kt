package app.circlet.ui.health

import app.circlet.core.HealthspanDomain
import app.circlet.core.HealthspanFactor
import app.circlet.ui.design.decimal
import app.circlet.ui.design.grouped
import app.circlet.ui.design.hoursMinutes
import kotlin.math.abs
import kotlin.math.roundToInt

/** The ends of a factor's bar, matching WHOOP's Healthspan screen. */
data class FactorScale(val low: Double, val high: Double, val lowLabel: String, val highLabel: String)

fun HealthspanFactor.scale(): FactorScale = when (this) {
    HealthspanFactor.SLEEP_CONSISTENCY -> FactorScale(40.0, 100.0, "40%", "100%")
    HealthspanFactor.HOURS_OF_SLEEP -> FactorScale(5.0, 8.0, "5h", "8h")
    HealthspanFactor.ZONES_1_3 -> FactorScale(0.0, 480.0, "0h", "8h")
    HealthspanFactor.ZONES_4_5 -> FactorScale(0.0, 60.0, "0h", "1h")
    HealthspanFactor.STRENGTH -> FactorScale(0.0, 120.0, "0h", "2h")
    HealthspanFactor.STEPS -> FactorScale(0.0, 16_000.0, "0K", "16K")
    HealthspanFactor.VO2_MAX -> FactorScale(15.0, 70.0, "15", "70")
    HealthspanFactor.RESTING_HEART_RATE -> FactorScale(40.0, 80.0, "40bpm", "80bpm")
    HealthspanFactor.LEAN_BODY_MASS -> FactorScale(60.0, 90.0, "60%", "90%")
}

/** Where [value] sits along the bar, 0 to 1. */
fun FactorScale.position(value: Double): Float = ((value - low) / (high - low)).toFloat().coerceIn(0f, 1f)

fun HealthspanFactor.title(): String = when (this) {
    HealthspanFactor.SLEEP_CONSISTENCY -> "Sleep consistency"
    HealthspanFactor.HOURS_OF_SLEEP -> "Hours of sleep"
    HealthspanFactor.ZONES_1_3 -> "Time in HR zones 1-3 (weekly)"
    HealthspanFactor.ZONES_4_5 -> "Time in HR zones 4-5 (weekly)"
    HealthspanFactor.STRENGTH -> "Strength activity time (weekly)"
    HealthspanFactor.STEPS -> "Steps"
    HealthspanFactor.VO2_MAX -> "VO2 max"
    HealthspanFactor.RESTING_HEART_RATE -> "RHR"
    HealthspanFactor.LEAN_BODY_MASS -> "Lean body mass"
}

/** The figure and its unit, as WHOOP sets them: "5:57" "h", "10,705" "Steps". */
fun HealthspanFactor.reading(value: Double): Pair<String, String> = when (this) {
    HealthspanFactor.SLEEP_CONSISTENCY, HealthspanFactor.LEAN_BODY_MASS -> "${value.roundToInt()}%" to ""
    HealthspanFactor.HOURS_OF_SLEEP -> hoursMinutes((value * 60).roundToInt()) to "h"
    HealthspanFactor.ZONES_1_3, HealthspanFactor.ZONES_4_5, HealthspanFactor.STRENGTH -> hoursMinutes(value.roundToInt()) to "h"
    HealthspanFactor.STEPS -> value.roundToInt().grouped() to "Steps"
    HealthspanFactor.VO2_MAX -> value.roundToInt().toString() to "ml/kg/min"
    HealthspanFactor.RESTING_HEART_RATE -> value.roundToInt().toString() to "bpm"
}

fun HealthspanDomain.title(): String = when (this) {
    HealthspanDomain.SLEEP -> "Sleep"
    HealthspanDomain.STRAIN -> "Strain"
    HealthspanDomain.FITNESS -> "Fitness"
}

/** "+1.1", "−0.5" or "0.0": the years a factor adds. */
fun signedYears(years: Double): String {
    val rounded = (years * 10).roundToInt() / 10.0
    return when {
        rounded > 0 -> "+${rounded.decimal()}"
        rounded < 0 -> "−${abs(rounded).decimal()}"
        else -> "0.0"
    }
}

/** The gap between Circlet Age and the calendar: ("0.9", "years older"), or ("0.0", "on track"). */
fun ageGap(age: Double, chronological: Double): Pair<String, String> {
    val gap = ((age - chronological) * 10).roundToInt() / 10.0
    return when {
        gap > 0 -> gap.decimal() to "years older"
        gap < 0 -> abs(gap).decimal() to "years younger"
        else -> "0.0" to "on track"
    }
}

/** WHOOP's four readings of Pace of Aging. */
fun paceWord(pace: Double): String = when {
    pace < 0.0 -> "Reversing"
    pace < 0.95 -> "Slowing"
    pace <= 1.05 -> "Steady"
    else -> "Accelerated"
}

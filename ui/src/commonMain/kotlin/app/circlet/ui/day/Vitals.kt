package app.circlet.ui.day

import app.circlet.core.DaySummary
import app.circlet.core.MetricKind
import app.circlet.core.ReferenceRange
import app.circlet.core.celsius
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.RangeStatus
import app.circlet.ui.design.forKind
import app.circlet.ui.design.rangeStatus
import app.circlet.ui.trends.digits
import app.circlet.ui.trends.format
import app.circlet.ui.trends.unit

/**
 * One overnight vital and where it sat against the user's own usual band.
 * [shown] is null when the night has no reading, and then so is [status]. [usual] is the line under the
 * number: the band it was judged against.
 */
data class Vital(
    val kind: MetricKind,
    val name: String,
    val short: String,
    val glyph: Glyph,
    val shown: String?,
    val unit: String,
    val status: RangeStatus?,
    val usual: String?,
)

fun vitals(day: DaySummary): List<Vital> {
    fun vital(kind: MetricKind, name: String, short: String, glyph: Glyph, value: Double?): Vital {
        val band = day.references.forKind(kind)?.personal
        return Vital(
            kind, name, short, glyph, value?.let(kind::format), kind.unit(),
            rangeStatus(value, band, kind.digits()), band?.takeIf { value != null }?.let { "Typical ${it.words(kind)}" },
        )
    }
    return listOf(
        vital(MetricKind.RESPIRATORY_RATE, "Respiratory rate", "Resp", Glyph.Lungs, day.heart.respiratoryRate.breathsPerMinute.value),
        vital(MetricKind.RESTING_HEART_RATE, "Resting heart rate", "RHR", Glyph.Heart, day.heart.resting.bpm.value?.toDouble()),
        vital(MetricKind.HRV, "Heart rate variability", "HRV", Glyph.Pulse, day.heart.hrv.rmssdMs.value),
        skinVital(day, vital(MetricKind.SKIN_TEMPERATURE, "Skin temperature", "Skin temp", Glyph.Thermometer, day.skinTemperature?.deviation?.value)),
    )
}

/** Degrees when the strap or WHOOP gives them, with the deviation underneath; the deviation alone on WHOOP 4.0. */
private fun skinVital(day: DaySummary, relative: Vital): Vital {
    val celsius = day.skinTemperature?.celsius ?: return relative
    return relative.copy(
        shown = MetricKind.RESPIRATORY_RATE.format(celsius),
        unit = "°C",
        status = relative.status ?: RangeStatus.LEARNING,
        usual = relative.shown?.let { "$it SD from typical" },
    )
}

/** What often moves a vital to the side it is out on. Null for a reading in its band, or for a kind that is not a vital. */
fun commonReasons(kind: MetricKind, status: RangeStatus?): String? {
    val high = when (status) {
        RangeStatus.ABOVE -> true
        RangeStatus.BELOW -> false
        else -> return null
    }
    return when (kind) {
        MetricKind.HRV ->
            if (high) "Rest and good recovery often raise HRV." else "Hard training, alcohol, short sleep, stress or getting ill often lower HRV."
        MetricKind.RESTING_HEART_RATE ->
            if (high) "Alcohol, a late meal, heat, stress, hard training or getting ill often raise it." else "Rest and better fitness often lower it."
        MetricKind.RESPIRATORY_RATE ->
            if (high) "A cold or chest illness, a warm room, alcohol or altitude often raise it." else "A single low night is usually ordinary variation."
        MetricKind.SKIN_TEMPERATURE ->
            if (high) "A warm room or bedding, alcohol, getting ill or the second half of a menstrual cycle often raise it." else "A cool room or a loose strap often lower it."
        else -> null
    }
}

/** A band's two ends in the metric's own format, such as "48–62". Signed ends are joined by a word, so no dash reads as a minus. */
fun ReferenceRange.words(kind: MetricKind): String =
    kind.format(low) + (if (kind == MetricKind.SKIN_TEMPERATURE) " to " else "–") + kind.format(high)

/**
 * What a night's vitals come to, in words that name the ones that are out.
 * [status] is null without a reading, [RangeStatus.LEARNING] while no vital has a band yet, and
 * otherwise [RangeStatus.IN] only when every judged vital is in its band.
 */
data class VitalsSummary(val headline: String, val detail: String, val status: RangeStatus?)

fun summarise(vitals: List<Vital>): VitalsSummary {
    val measured = vitals.filter { it.status != null }
    val judged = measured.filter { it.status != RangeStatus.LEARNING }
    val out = judged.filter { it.status != RangeStatus.IN }
    val learning = measured.size - judged.size
    return when {
        measured.isEmpty() -> VitalsSummary("No data", "Wear it overnight", null)
        judged.isEmpty() -> VitalsSummary("Learning", "Your typical range takes 7 nights", RangeStatus.LEARNING)
        out.isEmpty() -> VitalsSummary(
            "Within range",
            when {
                learning > 0 -> "${judged.size} in range, $learning still learning"
                judged.size == 1 -> "1 vital measured"
                else -> "All ${judged.size} vitals"
            },
            RangeStatus.IN,
        )
        else -> VitalsSummary(
            "${out.size} out of range",
            out.joinToString(", ") { "${it.short} ${if (it.status == RangeStatus.BELOW) "low" else "high"}" },
            out.first().status,
        )
    }
}

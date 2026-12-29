package app.circlet.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.MetricKind
import app.circlet.core.MetricReference
import app.circlet.core.ReferenceRange
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/** The visible span of a set of [RangeLanes], from [low] at the left edge to [high] at the right. */
data class RangeAxis(val low: Double, val high: Double) {
    /** Where [value] sits along it: 0 at the left edge, 1 at the right, clamped to the edges. */
    fun fraction(value: Double): Float = ((value - low) / (high - low)).coerceIn(0.0, 1.0).toFloat()
}

/**
 * The axis the lanes need to show every band and the value. Each end is padded by a tenth of the
 * span, or by one unit when the span is zero, so no band is drawn on the edge.
 * With nothing to show the axis is 0 to 1.
 */
fun rangeAxis(value: Double?, vararg bands: ReferenceRange?): RangeAxis {
    val points = bands.filterNotNull().flatMap { listOf(it.low, it.high) } + listOfNotNull(value)
    if (points.isEmpty()) return RangeAxis(0.0, 1.0)
    val low = points.reduce(::minOf)
    val high = points.reduce(::maxOf)
    val pad = if (high > low) (high - low) * 0.1 else 1.0
    return RangeAxis(low - pad, high + pad)
}

/** Where a reading sits against the user's own band. [LEARNING] is a reading with no band to judge it by yet. */
enum class RangeStatus { BELOW, IN, ABOVE, LEARNING }

/**
 * [value] against the user's own [band], both ends inclusive, or null without a reading.
 * Both are rounded to the [digits] the screen shows first, so a reading never looks inside a range it is judged outside of.
 */
fun rangeStatus(value: Double?, band: ReferenceRange?, digits: Int): RangeStatus? {
    if (value == null) return null
    if (band == null) return RangeStatus.LEARNING
    val scale = 10.0.pow(digits)
    fun shown(x: Double) = (x * scale).roundToLong()
    return when {
        shown(value) < shown(band.low) -> RangeStatus.BELOW
        shown(value) > shown(band.high) -> RangeStatus.ABOVE
        else -> RangeStatus.IN
    }
}

fun RangeStatus.words(): String = when (this) {
    RangeStatus.BELOW -> "Below your range"
    RangeStatus.IN -> "In your range"
    RangeStatus.ABOVE -> "Above your range"
    RangeStatus.LEARNING -> "Learning your range"
}

fun RangeStatus?.tint(): Color = when (this) {
    RangeStatus.IN -> Palette.Teal
    RangeStatus.BELOW, RangeStatus.ABOVE -> Palette.Warn
    RangeStatus.LEARNING, null -> Palette.Faint
}

/** The verdict on one reading: a coloured dot and the words for it. */
@Composable
fun RangeTag(status: RangeStatus?, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(Shapes.bar)
            .background(Palette.Inset)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(Shapes.pill).background(status.tint()))
        Spacer(Modifier.width(6.dp))
        Text(status?.words() ?: "No data", style = label(11.sp, Palette.Dim))
    }
}

/** The reference for [kind] in a day's references, or null when the day has none for it. */
fun List<MetricReference>.forKind(kind: MetricKind): MetricReference? = firstOrNull { it.kind == kind }

/** A skin temperature deviation as a signed number with no unit. The caller adds "SD". */
fun Double.signedDeviation(digits: Int = 1): String = (if (this < 0) "−" else "+") + abs(this).decimal(digits)

/** The user's own band as it is shown. It is an average plus and minus a spread, so on a fixed scale it could run past the top. */
internal fun MetricReference.shownBand(): ReferenceRange? {
    val top = when (kind) {
        MetricKind.RECOVERY, MetricKind.SLEEP_PERFORMANCE, MetricKind.SLEEP_EFFICIENCY, MetricKind.SLEEP_CONSISTENCY, MetricKind.STRESS -> 100.0
        MetricKind.STRAIN -> 21.0
        else -> Double.MAX_VALUE
    }
    return personal?.let { it.copy(high = it.high.coerceAtMost(top)) }
}

private val LaneHeight = 26.dp

/**
 * The user's own band and the ideal one as two lanes on the same scale, each with its name on the left and
 * its ends on the right, and one line down through both at [value]. Lanes that share a scale can be compared
 * at a glance and never draw over each other. Without an ideal band there is one lane; without a personal one,
 * its lane says why. [format] turns a band's end into the metric's own figure.
 */
@Composable
fun RangeLanes(value: Double?, ref: MetricReference, modifier: Modifier = Modifier, accent: Color = Palette.Teal, format: (Double) -> String) {
    val personal = ref.shownBand()
    val ideal = ref.ideal
    val axis = rangeAxis(value, personal, ideal)
    fun ends(band: ReferenceRange) = format(band.low) + (if (band.low < 0) " to " else "–") + format(band.high)
    val missing = if (ref.personalDays < LEARNING_DAYS) "Learning, ${ref.personalDays} of $LEARNING_DAYS days" else "Too steady to give a range"
    val spoken = listOfNotNull(
        "Your range " + (personal?.let { "${format(it.low)} to ${format(it.high)}" } ?: missing),
        ideal?.let { "Ideal ${format(it.low)} to ${format(it.high)}" },
    ).joinToString(". ")
    Column(modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp).clearAndSetSemantics { contentDescription = spoken }) {
        if (personal != null) {
            Lane("Your range", personal, ends(personal), axis, value, accent)
        } else {
            Row(Modifier.fillMaxWidth().height(LaneHeight), verticalAlignment = Alignment.CenterVertically) {
                Text("Your range", style = label(12.sp, Palette.Dim), maxLines = 1, modifier = Modifier.weight(1f))
                Text(missing, style = label(12.sp, Palette.Faint), maxLines = 1)
            }
        }
        if (ideal != null) Lane("Ideal", ideal, ends(ideal), axis, value, Palette.Mark)
    }
}

private const val LEARNING_DAYS = 7

/** One band on the shared [axis]. The side columns grow with the text size but match from lane to lane, so the scales line up. */
@Composable
private fun Lane(name: String, band: ReferenceRange, ends: String, axis: RangeAxis, value: Double?, color: Color) {
    val side = with(LocalDensity.current) { 74.sp.toDp() }
    Row(Modifier.fillMaxWidth().height(LaneHeight), verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = label(12.sp, Palette.Dim), maxLines = 1, modifier = Modifier.width(side))
        Canvas(Modifier.weight(1f).fillMaxHeight()) {
            val middle = size.height / 2
            val track = 2.dp.toPx()
            drawRoundRect(Palette.Track, Offset(0f, middle - track / 2), Size(size.width, track), CornerRadius(track / 2))
            val thick = 8.dp.toPx()
            val left = axis.fraction(band.low) * size.width
            val length = (axis.fraction(band.high) * size.width - left).coerceAtLeast(thick)
            drawRoundRect(color, Offset(left.coerceAtMost(size.width - length), middle - thick / 2), Size(length, thick), CornerRadius(thick / 2))
            if (value != null) {
                val line = 2.dp.toPx()
                val halo = 2.dp.toPx()
                val x = (axis.fraction(value) * size.width).coerceAtMost(size.width - halo - line / 2).coerceAtLeast(halo + line / 2)
                drawRect(Palette.Card, Offset(x - line / 2 - halo, 0f), Size(line + halo * 2, size.height))
                drawRect(Palette.White, Offset(x - line / 2, 0f), Size(line, size.height))
            }
        }
        Text(ends, style = number(12.5.sp), textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(side))
    }
}

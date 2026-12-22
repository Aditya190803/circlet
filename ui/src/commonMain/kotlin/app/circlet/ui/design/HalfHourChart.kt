package app.circlet.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.StressPoint
import app.circlet.core.stressByHalfHour
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.time.Instant

/** A half-hour slot as a clock range, such as "9:30 AM to 10:00 AM". */
internal fun halfHourLabel(slot: Int, twentyFourHour: Boolean): String =
    "${minuteLabel(slot * 30, twentyFourHour)} to ${minuteLabel((slot + 1) * 30 % 1440, twentyFourHour)}"

/** Something that filled a stretch of the day, such as sleep or a run, in minutes after midnight. */
data class DaySpan(val from: Int, val until: Int, val color: Color, val name: String)

/** Room at the right edge of a day chart for the numbers of its scale. */
internal val ScaleGutter = 38.dp

/** The round number a scale ends on: the first of 1, 2, 2.5, 4, 5 or 8 times a power of ten that holds [peak]. */
internal fun niceTop(peak: Double): Double {
    if (peak <= 0.0) return 1.0
    val power = 10.0.pow(floor(log10(peak)))
    return listOf(1.0, 2.0, 2.5, 4.0, 5.0, 8.0, 10.0).first { it * power >= peak * 0.9999 } * power
}

/** A line across [plot] at each value of the scale, with its number in the gutter. */
internal fun DrawScope.scaleLine(measurer: TextMeasurer, style: TextStyle, text: String, y: Float, plot: Float) {
    drawLine(Palette.CardLine, Offset(0f, y), Offset(plot, y), 1.dp.toPx())
    val layout = measurer.measure(text, style, maxLines = 1)
    drawText(layout, topLeft = Offset(size.width - layout.size.width, (y - layout.size.height / 2f).coerceAtLeast(0f)))
}

@Composable
internal fun scaleStyle() = TextStyle(fontFamily = Barlow, fontSize = 10.5.sp, color = Palette.Faint, fontFeatureSettings = "tnum")

/** The strip under a day chart that shows when the user slept and trained. */
internal fun DrawScope.spanStrip(spans: List<DaySpan>, top: Float, plot: Float) {
    val thick = 4.dp.toPx()
    for (span in spans) {
        val from = plot * span.from / 1440f
        val width = (plot * (span.until - span.from) / 1440f).coerceAtLeast(3.dp.toPx())
        drawRoundRect(span.color, Offset(from, top), Size(width, thick), CornerRadius(thick / 2))
    }
}

/** Names the colours of a strip. One entry a name, however many times it happened. */
@Composable
internal fun SpanLegend(spans: List<DaySpan>, typical: Boolean = false) {
    val named = spans.distinctBy { it.name }.take(3)
    if (named.isEmpty() && !typical) return
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (span in named) LegendKey(span.color, span.name)
        if (typical) LegendKey(Palette.Ghost, "Your usual day")
    }
}

@Composable
private fun LegendKey(color: Color, name: String) {
    Canvas(Modifier.size(width = 12.dp, height = 4.dp)) { drawRoundRect(color, cornerRadius = CornerRadius(size.height / 2)) }
    Spacer(Modifier.width(6.dp))
    Text(name, style = label(11.sp, Palette.Faint), maxLines = 1)
    Spacer(Modifier.width(14.dp))
}

/**
 * One day as a bar per half hour, midnight to midnight. A null value is a slot with no reading and
 * draws nothing. The scale ends on a round number above the tallest bar, unless [max] fixes it.
 * [typical] is drawn behind the bars as the user's usual day. [spans] mark sleep and workouts underneath.
 * Tap a bar, or hold and drag across them, to read one.
 */
@Composable
fun HalfHourChart(
    values: List<Double?>,
    color: (Double) -> Color,
    reading: (Double) -> String,
    emptyText: String,
    description: String,
    modifier: Modifier = Modifier,
    max: Double? = null,
    scale: (Double) -> String = reading,
    typical: List<Double?>? = null,
    spans: List<DaySpan> = emptyList(),
) {
    val twentyFourHour = LocalTimeFormat.current.twentyFourHour
    val filled = remember(values) { values.indices.filter { values[it] != null }.toSet() }
    val peak = values.filterNotNull().maxOrNull()
    val usual = typical?.takeIf { peak != null && it.size == values.size && it.any { slot -> slot != null } }
    val top = max ?: niceTop(maxOf(peak ?: 0.0, usual?.filterNotNull()?.maxOrNull() ?: 0.0))
    var touch by remember(values.size) { mutableStateOf<Float?>(null) }
    val held = touch?.let { scrubSlot(filled, it, values.size) }
    val reveal = rememberReveal(filled.isEmpty(), durationMs = 560)
    val measurer = rememberTextMeasurer()
    val style = scaleStyle()
    val summary = remember(values, twentyFourHour) {
        val high = values.withIndex().filter { it.value != null }.maxByOrNull { it.value!! }
        if (high == null) emptyText else "$description. Highest ${reading(high.value!!)}, ${halfHourLabel(high.index, twentyFourHour)}."
    }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(22.dp), verticalAlignment = Alignment.CenterVertically) {
            if (held != null) {
                Text(reading(values[held] ?: 0.0), style = number(15.sp, Palette.White))
                val during = spans.firstOrNull { it.from < (held + 1) * 30 && it.until > held * 30 }?.name
                Text(
                    "  ${halfHourLabel(held, twentyFourHour)}${if (during == null) "" else " · $during"}",
                    style = label(11.5.sp, Palette.Dim), maxLines = 1,
                )
            } else if (peak != null) {
                Text(SCRUB_HINT, style = label(11.sp, Palette.Faint))
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(contentAlignment = Alignment.Center) {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(138.dp)
                    .scrub(values.size, ScaleGutter) { touch = it }
                    .semantics { contentDescription = summary },
            ) {
                val plot = size.width - ScaleGutter.toPx()
                val headroom = 6.dp.toPx()
                val floor = size.height - 12.dp.toPx()
                fun y(value: Double) = floor - (floor - headroom) * (value / top).toFloat().coerceIn(0f, 1f)
                for (part in 0..2) scaleLine(measurer, style, if (peak == null) "" else scale(top * part / 2), y(top * part / 2), plot)
                val slot = plot / values.size
                val bar = slot * 0.68f
                usual?.forEachIndexed { i, value ->
                    if (value == null || value <= 0) return@forEachIndexed
                    drawRect(Palette.Veil, Offset(i * slot, y(value)), Size(slot, floor - y(value)))
                    drawLine(Palette.Ghost, Offset(i * slot, y(value)), Offset((i + 1) * slot, y(value)), 1.dp.toPx())
                }
                values.forEachIndexed { i, value ->
                    if (value == null || value <= 0) return@forEachIndexed
                    val height = ((floor - y(value)) * reveal).coerceAtLeast(2.dp.toPx())
                    val tint = color(value)
                    drawRoundRect(
                        if (held != null && held != i) tint.copy(alpha = 0.3f) else tint,
                        Offset(i * slot + (slot - bar) / 2, floor - height),
                        Size(bar, height),
                        CornerRadius(minOf(bar / 2, 2.dp.toPx())),
                    )
                }
                spanStrip(spans, floor + 5.dp.toPx(), plot)
            }
            if (peak == null) ChartNote(emptyText)
        }
        Spacer(Modifier.height(4.dp))
        DayAxis(Modifier.padding(end = ScaleGutter))
        SpanLegend(spans, typical = usual != null)
    }
}

/** Stress through one day, warmer as it rises, on the same 0 to 3 scale as the dial. [dayStart] is local midnight. */
@Composable
fun StressTimeline(
    points: List<StressPoint>,
    dayStart: Instant,
    emptyText: String,
    modifier: Modifier = Modifier,
    spans: List<DaySpan> = emptyList(),
) {
    HalfHourChart(
        values = remember(points, dayStart) { stressByHalfHour(points, dayStart) },
        color = { Palette.stress(it) },
        reading = ::stressOnThree,
        emptyText = emptyText,
        description = "Stress in each half hour of the day",
        modifier = modifier,
        max = 100.0,
        spans = spans,
    )
}

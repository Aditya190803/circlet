package app.circlet.ui.day

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.DaySummary
import app.circlet.core.MetricKind
import app.circlet.core.StressPoint
import app.circlet.ui.design.AbsentDash
import app.circlet.ui.design.EaseOutCubic
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.caps
import app.circlet.ui.design.decimal
import app.circlet.ui.design.forKind
import app.circlet.ui.design.grouped
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.label
import app.circlet.ui.design.number
import app.circlet.ui.design.pressable
import app.circlet.ui.design.rememberReveal
import app.circlet.ui.state.DayUiState

/** One overnight vital and whether it sat inside the user's own normal band. [inRange] is null without a band. */
data class Vital(val kind: MetricKind, val name: String, val short: String, val glyph: Glyph, val value: Double?, val shown: String?, val inRange: Boolean?)

fun vitals(day: DaySummary): List<Vital> {
    fun vital(kind: MetricKind, name: String, short: String, glyph: Glyph, value: Double?, shown: String?): Vital {
        val band = day.references.forKind(kind)?.personal
        return Vital(kind, name, short, glyph, value, shown, if (value == null || band == null) null else value in band.low..band.high)
    }
    val resp = day.heart.respiratoryRate.breathsPerMinute.value
    val rhr = day.heart.resting.bpm.value?.toDouble()
    val hrv = day.heart.hrv.rmssdMs.value
    return listOf(
        vital(MetricKind.RESPIRATORY_RATE, "Respiratory rate", "Resp", Glyph.Lungs, resp, resp?.decimal()),
        vital(MetricKind.RESTING_HEART_RATE, "Resting heart rate", "RHR", Glyph.Heart, rhr, rhr?.decimal(0)),
        vital(MetricKind.HRV, "Heart rate variability", "HRV", Glyph.Pulse, hrv, hrv?.decimal(0)),
    )
}

/** Today against the average of the days before it, the way WHOOP's dashboard reads. */
private class DashMetric(
    val kind: MetricKind,
    val glyph: Glyph,
    val name: String,
    val today: Double?,
    val baseline: Double?,
    val higherIsBetter: Boolean?,
    val format: (Double) -> String,
)

@Composable
fun Dashboard(state: DayUiState, summary: DaySummary?, loading: Boolean, onOpenMetric: (MetricKind) -> Unit) {
    if (summary == null) {
        repeat(4) { Skeleton(Modifier.fillMaxWidth().height(64.dp).clip(Shapes.card)) }
        if (!loading) Text("Your dashboard fills in once the strap has synced a day.", style = label(12.sp, Palette.Faint))
        return
    }
    val earlier = state.earlier.takeLast(7)
    fun base(pick: (DaySummary) -> Double?) = average(earlier.mapNotNull(pick))
    val rows = listOf(
        DashMetric(MetricKind.HRV, Glyph.Pulse, "Heart rate variability", summary.heart.hrv.rmssdMs.value, base { it.heart.hrv.rmssdMs.value }, true) { it.decimal(0) },
        DashMetric(MetricKind.RESTING_HEART_RATE, Glyph.Heart, "Resting heart rate", summary.heart.resting.bpm.value?.toDouble(), base { it.heart.resting.bpm.value?.toDouble() }, false) { it.decimal(0) },
        DashMetric(MetricKind.RESPIRATORY_RATE, Glyph.Lungs, "Respiratory rate", summary.heart.respiratoryRate.breathsPerMinute.value, base { it.heart.respiratoryRate.breathsPerMinute.value }, null) { it.decimal() },
        DashMetric(MetricKind.SLEEP_DURATION, Glyph.Moon, "Hours of sleep", summary.sleep.value?.timeAsleep?.toMinutes()?.toDouble(), base { it.sleep.value?.timeAsleep?.toMinutes()?.toDouble() }, true) { hoursMinutes(it.toInt()) },
        DashMetric(MetricKind.STEPS, Glyph.Steps, "Steps", summary.steps.count.value?.toDouble(), base { it.steps.count.value?.toDouble() }, true) { it.toInt().grouped() },
        DashMetric(MetricKind.CALORIES, Glyph.Flame, "Calories", summary.calories.value?.toDouble(), base { it.calories.value?.toDouble() }, null) { it.toInt().grouped() },
        DashMetric(MetricKind.VO2_MAX, Glyph.Cycle, "VO₂ max", summary.vo2Max.mlPerKgMin.value, base { it.vo2Max.mlPerKgMin.value }, true) { it.decimal(0) },
    )
    for (row in rows) DashRow(row) { onOpenMetric(row.kind) }
}

@Composable
private fun DashRow(row: DashMetric, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(Shapes.card)
            .background(Palette.CardFill)
            .border(1.dp, Palette.CardRim, Shapes.card)
            .pressable(pressedScale = 0.98f, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(row.glyph, Palette.Dim, 21.dp)
        Spacer(Modifier.width(14.dp))
        Text(row.name.uppercase(), style = caps(10.5.sp), modifier = Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val today = row.today
                if (today == null) AbsentDash() else Text(row.format(today), style = number(21.sp))
                Spacer(Modifier.width(8.dp))
                TrendMark(today, row.baseline, row.higherIsBetter)
            }
            row.baseline?.let { Text(row.format(it), style = number(10.sp, Palette.Dim).copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(end = 16.dp)) }
        }
        Icon(Glyph.ChevronRight, Palette.Faint, 14.dp, Modifier.padding(start = 8.dp))
    }
}

/** A small triangle: up or down against the baseline, green when that direction is good and orange when it is not. */
@Composable
fun TrendMark(today: Double?, baseline: Double?, higherIsBetter: Boolean?) {
    Canvas(Modifier.size(8.dp)) {
        if (today == null || baseline == null || today == baseline) {
            drawCircle(Palette.Faint, radius = size.minDimension * 0.32f)
            return@Canvas
        }
        val up = today > baseline
        val good = higherIsBetter?.let { it == up }
        val color = when (good) {
            true -> Palette.Teal
            false -> Palette.Warn
            null -> Palette.Faint
        }
        val path = Path().apply {
            if (up) {
                moveTo(size.width / 2, size.height * 0.15f); lineTo(size.width, size.height * 0.8f); lineTo(0f, size.height * 0.8f)
            } else {
                moveTo(0f, size.height * 0.2f); lineTo(size.width, size.height * 0.2f); lineTo(size.width / 2, size.height * 0.85f)
            }
            close()
        }
        drawPath(path, color)
    }
}

/** The day's stress as a smooth band-coloured curve with gradient area fill, animated reveal, and a pulsing live dot. */
@Composable
fun StressLine(points: List<StressPoint>, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val format = LocalTimeFormat.current
    val axis = TextStyle(fontFamily = app.circlet.ui.design.Barlow, fontSize = 9.sp, color = Palette.Faint)
    val reveal = rememberReveal(points.size to points.lastOrNull()?.at, durationMs = 720)
    val pulse = rememberInfiniteTransition(label = "stressDot")
    val haloScale by pulse.animateFloat(
        1f, 2.5f,
        infiniteRepeatable(tween(1600, easing = EaseOutCubic), RepeatMode.Restart),
        label = "stressHaloScale",
    )
    val haloAlpha by pulse.animateFloat(
        0.5f, 0f,
        infiniteRepeatable(tween(1600, easing = EaseOutCubic), RepeatMode.Restart),
        label = "stressHaloAlpha",
    )
    Canvas(modifier.fillMaxWidth().height(140.dp)) {
        val left = 22.dp.toPx()
        val bottom = size.height - 18.dp.toPx()
        val top = 6.dp.toPx()
        fun y(score: Double) = bottom - (score / 100.0).toFloat().coerceIn(0f, 1f) * (bottom - top)
        for ((i, line) in listOf(0.0, 33.0, 67.0, 100.0).withIndex()) {
            drawLine(Color(0x12FFFFFF), Offset(left, y(line)), Offset(size.width, y(line)), 1f)
            drawText(measurer, listOf("0", "1", "2", "3")[i], Offset(0f, y(line) - 6.dp.toPx()), axis)
        }
        if (points.size < 2) return@Canvas
        val start = points.first().at.toEpochMilli()
        val span = (points.last().at.toEpochMilli() - start).coerceAtLeast(1)
        fun x(p: StressPoint) = left + (p.at.toEpochMilli() - start).toFloat() / span * (size.width - left - 6.dp.toPx())
        val coords = points.map { Offset(x(it), y(it.score)) }
        val linePath = smoothCurvePath(coords)
        val areaPath = Path().apply {
            addPath(linePath)
            lineTo(coords.last().x, bottom)
            lineTo(coords.first().x, bottom)
            close()
        }
        val bands = Brush.verticalGradient(
            0f to Palette.StressHigh, 0.33f to Palette.StressHigh, 0.34f to Palette.StressMid,
            0.66f to Palette.StressMid, 0.67f to Palette.StressLow, 1f to Palette.StressLow,
            startY = top, endY = bottom,
        )
        val fillBands = Brush.verticalGradient(
            0f to Palette.StressHigh.copy(alpha = 0.22f),
            0.45f to Palette.StressMid.copy(alpha = 0.14f),
            0.85f to Palette.StressLow.copy(alpha = 0.06f),
            1f to Color.Transparent,
            startY = top,
            endY = bottom,
        )
        val clipRight = left + (size.width - left) * reveal
        clipRect(left = left, top = 0f, right = clipRight, bottom = bottom + 4.dp.toPx()) {
            drawPath(areaPath, fillBands)
            drawPath(linePath, bands, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val last = points.last()
        val lastOffset = coords.last()
        if (reveal > 0.92f) {
            val dotColor = Palette.stress(last.score)
            drawCircle(dotColor.copy(alpha = haloAlpha), 3.4.dp.toPx() * haloScale, lastOffset)
            drawCircle(Palette.White, 3.2.dp.toPx(), lastOffset)
        }
        drawText(measurer, format.time(points.first().at), Offset(left, bottom + 4.dp.toPx()), axis)
        val end = measurer.measure(format.time(last.at), axis.copy(color = Palette.White))
        drawText(end, topLeft = Offset(size.width - end.size.width, bottom + 4.dp.toPx()))
    }
}

/** WHOOP's week chart: strain on a 0-21 line with soft area fill, recovery on a 0-100 line, today's column shaded. */
@Composable
fun StrainRecoveryChart(strain: List<Double?>, recovery: List<Int?>, days: List<String>) {
    val measurer = rememberTextMeasurer()
    val small = TextStyle(fontFamily = app.circlet.ui.design.Barlow, fontSize = 9.sp, color = Palette.Faint)
    val value = TextStyle(fontFamily = app.circlet.ui.design.Barlow, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    val reveal = rememberReveal(strain to recovery, durationMs = 740)
    Canvas(Modifier.fillMaxWidth().height(250.dp)) {
        val left = 18.dp.toPx()
        val right = size.width - 28.dp.toPx()
        val top = 18.dp.toPx()
        val bottom = size.height - 40.dp.toPx()
        val n = strain.size
        val step = (right - left - 20.dp.toPx()) / (n - 1).coerceAtLeast(1)
        fun x(i: Int) = left + 10.dp.toPx() + i * step
        fun ys(v: Double) = bottom - (v / 21.0).toFloat() * (bottom - top)
        fun yr(v: Int) = bottom - v / 100f * (bottom - top)
        drawRoundRect(
            Color(0x14FFFFFF),
            Offset(x(n - 1) - 13.dp.toPx(), top - 8.dp.toPx()),
            Size(26.dp.toPx(), bottom - top + 46.dp.toPx()),
            CornerRadius(7.dp.toPx()),
        )
        for (s in listOf(0, 7, 14, 21)) {
            drawLine(Color(0x0FFFFFFF), Offset(left, ys(s.toDouble())), Offset(right, ys(s.toDouble())), 1f)
            drawText(measurer, "$s", Offset(0f, ys(s.toDouble()) - 6.dp.toPx()), small.copy(color = Palette.Strain))
        }
        for ((v, c) in listOf(100 to Palette.RecoveryHigh, 66 to Palette.RecoveryMid, 33 to Palette.RecoveryLow, 0 to Palette.RecoveryLow)) {
            val t = measurer.measure("$v%", small.copy(color = c))
            drawText(t, topLeft = Offset(size.width - t.size.width, yr(v) - 6.dp.toPx()))
        }
        val strainPts = strain.mapIndexed { i, v -> v?.let { Offset(x(i), ys(it)) } }
        val recoveryPts = recovery.mapIndexed { i, v -> v?.let { Offset(x(i), yr(it)) } }
        val clipRight = left + (right - left + 12.dp.toPx()) * reveal
        clipRect(left = left, top = 0f, right = clipRight, bottom = bottom + 8.dp.toPx()) {
            // Subtle area fill under Strain curve
            val validStrain = strainPts.filterNotNull()
            if (validStrain.size >= 2) {
                val area = Path().apply {
                    addPath(smoothCurvePath(validStrain))
                    lineTo(validStrain.last().x, bottom)
                    lineTo(validStrain.first().x, bottom)
                    close()
                }
                drawPath(
                    area,
                    Brush.verticalGradient(
                        listOf(Palette.Strain.copy(alpha = 0.20f), Color.Transparent),
                        startY = top,
                        endY = bottom,
                    ),
                )
            }
            polyline(strainPts, Palette.Strain)
            polyline(recoveryPts, Color(0x66FFFFFF))
        }
        for (i in 0 until n) {
            val s = strain[i]
            val r = recovery[i]
            val sy = s?.let { ys(it) }
            val ry = r?.let { yr(it) }
            val visible = x(i) <= clipRight
            if (visible && r != null && ry != null) {
                val c = Palette.recovery(r)
                dot(Offset(x(i), ry), c, glow = i == n - 1)
                val t = measurer.measure("$r%", value.copy(color = c))
                val above = sy == null || ry <= sy
                drawText(t, topLeft = Offset(x(i) - t.size.width / 2, if (above) ry - t.size.height - 4.dp.toPx() else ry + 5.dp.toPx()))
            }
            if (visible && s != null && sy != null) {
                dot(Offset(x(i), sy), Palette.Strain, glow = i == n - 1)
                val t = measurer.measure(s.decimal(), value.copy(color = Palette.Strain))
                val above = ry == null || sy < ry
                drawText(t, topLeft = Offset(x(i) - t.size.width / 2, if (above) sy - t.size.height - 4.dp.toPx() else sy + 5.dp.toPx()))
            }
            val d = measurer.measure(days[i], small.copy(color = if (i == n - 1) Palette.White else Palette.Faint))
            drawText(d, topLeft = Offset(x(i) - d.size.width / 2, bottom + 14.dp.toPx()))
        }
    }
}

private fun smoothCurvePath(points: List<Offset>): Path {
    val path = Path()
    if (points.isEmpty()) return path
    path.moveTo(points[0].x, points[0].y)
    if (points.size == 1) return path
    for (i in 0 until points.lastIndex) {
        val p0 = points[i]
        val p1 = points[i + 1]
        val midX = (p0.x + p1.x) * 0.5f
        path.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
    }
    return path
}

private fun DrawScope.polyline(points: List<Offset?>, color: Color) {
    val run = mutableListOf<Offset>()
    fun flush() {
        if (run.size >= 2) {
            drawPath(
                smoothCurvePath(run),
                color,
                style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        run.clear()
    }
    for (p in points) {
        if (p != null) run += p else flush()
    }
    flush()
}

private fun DrawScope.dot(at: Offset, color: Color, glow: Boolean = false) {
    if (glow) {
        drawCircle(color.copy(alpha = 0.25f), 7.dp.toPx(), at)
    }
    drawCircle(Palette.Card, 3.8.dp.toPx(), at)
    drawCircle(color, 3.8.dp.toPx(), at, style = Stroke(1.8.dp.toPx()))
}

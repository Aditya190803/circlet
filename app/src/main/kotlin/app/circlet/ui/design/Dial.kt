package app.circlet.ui.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Alpha that breathes between 1 and [low] while something is loading. */
@Composable
fun breathing(low: Float = 0.35f): State<Float> {
    val pulse = rememberInfiniteTransition(label = "breathing")
    return pulse.animateFloat(1f, low, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alpha")
}

/**
 * The signature dial.
 * Sweeps smoothly from 0 on first appearance and glides when [fraction] changes.
 * A null [fraction] draws a dashed outline for the caller to put the metric's glyph in.
 * [loading] draws a breathing track and ignores [fraction].
 * [marker] is a notch on the ring at that fraction, used for a target.
 */
@Composable
fun Ring(
    fraction: Float?,
    color: Color,
    size: Dp,
    stroke: Dp,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    marker: Float? = null,
    band: ClosedFloatingPointRange<Float>? = null,
    delayMs: Int = 0,
    ambientGlow: Boolean = false,
    content: @Composable () -> Unit,
) {
    AnimatedRing(fraction, color, size, stroke, modifier, loading, marker, band, delayMs, ambientGlow) { content() }
}

@Composable
private fun AnimatedRing(
    fraction: Float?,
    color: Color,
    size: Dp,
    stroke: Dp,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    marker: Float? = null,
    band: ClosedFloatingPointRange<Float>? = null,
    delayMs: Int = 0,
    ambientGlow: Boolean = false,
    content: @Composable (progress: Float) -> Unit,
) {
    val target = (fraction ?: 0f).coerceIn(0f, 1f)
    val sweepAnim = remember { Animatable(0f) }
    val progressAnim = remember { Animatable(0f) }
    LaunchedEffect(target, loading) {
        if (loading) {
            sweepAnim.snapTo(0f)
            progressAnim.snapTo(0f)
        } else {
            val firstLaunch = sweepAnim.value == 0f && target > 0f
            if (firstLaunch && delayMs > 0) delay(delayMs.toLong())
            if (firstLaunch) {
                progressAnim.snapTo(0f)
            }
            sweepAnim.animateTo(target, tween(Motion.RING, easing = EaseOutExpo))
        }
    }
    LaunchedEffect(target, loading) {
        if (!loading && target > 0f) {
            if (progressAnim.value == 0f && delayMs > 0) delay(delayMs.toLong())
            progressAnim.animateTo(1f, tween((Motion.RING * 0.85f).toInt(), easing = EaseOutExpo))
        }
    }
    val sweep = sweepAnim.value
    val animatedColor by animateColorAsState(color, tween(420, easing = EaseOutCubic), label = "ringColor")
    val breath by breathing()
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = stroke.toPx()
            val inset = Offset(w / 2, w / 2)
            val arc = Size(this.size.width - w, this.size.height - w)
            if (ambientGlow && !loading && fraction != null && sweep > 0.01f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedColor.copy(alpha = 0.13f * (sweep / target.coerceAtLeast(0.01f)).coerceIn(0f, 1f)),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = this.size.minDimension * 0.56f,
                    ),
                    radius = this.size.minDimension * 0.56f,
                )
            }
            when {
                loading -> drawArc(
                    Palette.Track.copy(alpha = Palette.Track.alpha * breath),
                    0f, 360f, false, inset, arc,
                    style = Stroke(w),
                )
                fraction == null -> {
                    // Fit a whole number of dashes around the circle so there is no seam.
                    val circumference = (Math.PI * arc.width).toFloat()
                    val unit = circumference / Math.round(circumference / (w * 1.5f))
                    val dash = PathEffect.dashPathEffect(floatArrayOf(unit * 0.22f, unit * 0.78f))
                    drawArc(
                        Palette.Ghost, -90f, 360f, false, inset, arc,
                        style = Stroke(w * 0.5f, cap = StrokeCap.Round, pathEffect = dash),
                    )
                }
                else -> {
                    drawArc(Palette.Track, 0f, 360f, false, inset, arc, style = Stroke(w))
                    if (band != null) {
                        val from = band.start.coerceIn(0f, 1f)
                        val to = band.endInclusive.coerceIn(0f, 1f)
                        drawArc(
                            Palette.StrainTarget,
                            -90f + 360f * from,
                            360f * (to - from),
                            false,
                            inset,
                            arc,
                            style = Stroke(w, cap = StrokeCap.Round),
                        )
                    }
                    if (sweep > 0f) {
                        val degrees = 360f * sweep
                        // Soft outer glow halo behind the active ring.
                        drawArc(
                            animatedColor.copy(alpha = 0.18f),
                            -90f, degrees, false, inset, arc,
                            style = Stroke(w * 1.85f, cap = StrokeCap.Round),
                        )
                        drawArc(
                            animatedColor,
                            -90f, degrees, false, inset, arc,
                            style = Stroke(w, cap = StrokeCap.Round),
                        )
                        // Subtle bright cap highlight on the leading tip of the arc.
                        if (sweep > 0.03f && sweep < 0.995f) {
                            val endRad = Math.toRadians(-90.0 + degrees)
                            val radius = arc.width / 2f
                            val tip = Offset(
                                center.x + (radius * cos(endRad)).toFloat(),
                                center.y + (radius * sin(endRad)).toFloat(),
                            )
                            drawCircle(Color.White.copy(alpha = 0.55f), radius = w * 0.24f, center = tip)
                        }
                    }
                }
            }
            if (marker != null && !loading) {
                val angle = Math.toRadians(360.0 * marker.coerceIn(0f, 1f) - 90.0)
                val radius = arc.width / 2
                val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                drawLine(
                    Palette.White,
                    center + direction * (radius - w * 0.55f),
                    center + direction * (radius + w * 0.55f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        content(progressAnim.value)
    }
}

/** Smoothly counts a formatted numeric string up during ring entrance while preserving its precision. */
private fun countUp(raw: String, progress: Float): String {
    if (progress >= 0.995f) return raw
    val asInt = raw.toIntOrNull()
    if (asInt != null) return (asInt * progress).roundToInt().toString()
    val asDouble = raw.toDoubleOrNull()
    if (asDouble != null) {
        val decimals = raw.substringAfter('.', "").length
        return "%.${decimals}f".format(asDouble * progress)
    }
    return raw
}

@Composable
fun RingValue(value: String, unit: String, size: TextUnit, color: Color = Palette.White) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, style = number(size, color))
        if (unit.isNotEmpty()) Text(unit, style = number(size * 0.58f, color), modifier = Modifier.padding(bottom = (size.value * 0.1f).dp))
    }
}

/** A home-screen dial: ring, animated count-up value, and the metric's name underneath. */
@Composable
fun MetricDial(
    title: String,
    glyph: Glyph,
    color: Color,
    value: String?,
    unit: String,
    fraction: Float?,
    loading: Boolean = false,
    marker: Float? = null,
    band: ClosedFloatingPointRange<Float>? = null,
    delayMs: Int = 0,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .pressable(pressedScale = 0.93f, role = Role.Button, onClickLabel = "Open $title", onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        AnimatedRing(
            if (value == null) null else fraction, color, 88.dp, 6.dp, loading = loading,
            marker = if (value == null) null else marker, band = if (value == null) null else band,
            delayMs = delayMs,
        ) { progress ->
            when {
                loading -> Unit
                value == null -> Icon(glyph, Palette.Faint, 26.dp)
                else -> RingValue(countUp(value, progress), unit, 28.sp)
            }
        }
        Spacer(Modifier.height(9.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title.uppercase(), style = caps(11.sp))
            Icon(Glyph.ChevronRight, Palette.White, 11.dp, Modifier.padding(start = 4.dp))
        }
    }
}

/** The large dial that opens a detail screen, with ambient glow and one sentence under it. */
@Composable
fun HeroDial(
    caption: String,
    glyph: Glyph,
    color: Color,
    value: String?,
    unit: String,
    fraction: Float?,
    message: String,
    loading: Boolean = false,
    marker: Float? = null,
    band: ClosedFloatingPointRange<Float>? = null,
) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(16.dp))
        AnimatedRing(
            if (value == null) null else fraction, color, 260.dp, 14.dp, loading = loading,
            marker = if (value == null) null else marker, band = if (value == null) null else band,
            ambientGlow = true,
        ) { progress ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (!loading) Text("CIRCLET", style = wordmark(16.sp, Palette.Faint))
                Spacer(Modifier.height(14.dp))
                when {
                    loading -> Unit
                    value == null -> {
                        Icon(glyph, Palette.Faint, 44.dp)
                        Spacer(Modifier.height(10.dp))
                    }
                    else -> RingValue(countUp(value, progress), unit, 69.sp)
                }
                if (!loading) {
                    Text(
                        caption.uppercase(), style = caps(13.sp), textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 150.dp),
                    )
                }
            }
        }
        if (loading) {
            Spacer(Modifier.height(18.dp))
            Skeleton(Modifier.size(width = 240.dp, height = 14.dp))
        } else if (value == null) {
            Spacer(Modifier.height(18.dp))
            Text(message, style = body(13.sp), textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 20.dp))
        }
        Spacer(Modifier.height(10.dp))
    }
}

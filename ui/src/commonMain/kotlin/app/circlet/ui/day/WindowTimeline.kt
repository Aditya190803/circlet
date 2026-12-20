package app.circlet.ui.day

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.SmallButton
import app.circlet.ui.design.Space
import app.circlet.ui.design.caps
import app.circlet.ui.design.label
import app.circlet.ui.design.minutesWords
import app.circlet.ui.design.number
import app.circlet.ui.design.springBouncy
import app.circlet.ui.design.springSnappy
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.toLocalDateTime

private val TrackHeight = 150.dp

/**
 * A stretch of time drawn over the heart rate behind it, with the window from [window]'s start to
 * its end lit between two handles. Drag a handle, or tap where it should go, to move it to the
 * nearest five minutes; the buttons under the track move the last handle touched by one minute.
 * A held handle grows and follows the finger; a tap or a button glides it. Each step ticks, a step
 * onto the hour ticks firmer, and arriving at a limit (the span, now, the shortest window) buzzes once
 * until the handle leaves it.
 * [startLabel] and [endLabel] name the two ends, such as FELL ASLEEP and WOKE UP.
 */
@Composable
internal fun WindowTimeline(
    span: EditSpan,
    window: Pair<Instant, Instant>,
    heartRate: List<Int?>,
    color: Color,
    startLabel: String,
    endLabel: String,
    onChange: (Pair<Instant, Instant>) -> Unit,
) {
    val format = LocalTimeFormat.current
    val haptics = LocalHapticFeedback.current
    var active by remember { mutableStateOf(Handle.END) }
    var held by remember { mutableStateOf(false) }
    var pinned by remember { mutableStateOf(false) }
    val current by rememberUpdatedState(window)
    val report by rememberUpdatedState(onChange)

    fun move(handle: Handle, to: Instant, snap: Duration = SNAP, tick: Boolean = true) {
        val next = moveHandle(span, current, handle, to, snap)
        val moved = if (handle == Handle.START) next.first else next.second
        val limited = touchesLimit(span, current, handle, moved)
        if (limited && !pinned) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        pinned = limited
        if (next != current) {
            if (tick && !limited) {
                val onTheHour = moved.toLocalDateTime(format.zone).minute == 0
                haptics.performHapticFeedback(if (onTheHour) HapticFeedbackType.SegmentTick else HapticFeedbackType.TextHandleMove)
            }
            report(next)
        }
    }

    val leftEdge = remember(span) { Animatable(span.fraction(window.first)) }
    val rightEdge = remember(span) { Animatable(span.fraction(window.second)) }
    LaunchedEffect(span, window.first, held) {
        if (held) leftEdge.snapTo(span.fraction(window.first)) else leftEdge.animateTo(span.fraction(window.first), springSnappy())
    }
    LaunchedEffect(span, window.second, held) {
        if (held) rightEdge.snapTo(span.fraction(window.second)) else rightEdge.animateTo(span.fraction(window.second), springSnappy())
    }
    fun grow(handle: Handle) = when {
        handle != active -> 1f
        held -> 1.3f
        else -> 1.12f
    }
    val startGrow by animateFloatAsState(grow(Handle.START), springBouncy(), label = "startGrow")
    val endGrow by animateFloatAsState(grow(Handle.END), springBouncy(), label = "endGrow")
    val glow by animateFloatAsState(if (held) 0.26f else 0.16f, springSnappy(), label = "glow")

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            EndReadout(startLabel, format.time(window.first), active == Handle.START, Alignment.Start, Modifier.weight(1f)) { active = Handle.START }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(minutesWords((window.second - window.first).inWholeMinutes), style = number(15.sp, color))
                Text("TOTAL", style = caps(9.sp, Palette.Faint))
            }
            EndReadout(endLabel, format.time(window.second), active == Handle.END, Alignment.End, Modifier.weight(1f)) { active = Handle.END }
        }
        Spacer(Modifier.height(Space.md))
        Box(
            Modifier
                .fillMaxWidth()
                .height(TrackHeight)
                .clip(Shapes.card)
                .background(Palette.Well)
                .border(1.dp, Palette.WellEdge, Shapes.card)
                .pointerInput(span) {
                    detectTapGestures { offset ->
                        val fraction = offset.x / size.width
                        val handle = nearerHandle(span, current, fraction)
                        active = handle
                        pinned = false
                        move(handle, span.reach(fraction))
                    }
                }
                .pointerInput(span) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            active = nearerHandle(span, current, offset.x / size.width)
                            held = true
                            pinned = false
                        },
                        onDragEnd = { held = false },
                        onDragCancel = { held = false },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            move(active, span.reach(change.position.x / size.width))
                        },
                    )
                }
                .semantics { contentDescription = "$startLabel ${format.time(window.first)}, $endLabel ${format.time(window.second)}" },
        ) {
            Canvas(Modifier.fillMaxWidth().height(TrackHeight)) {
                val left = size.width * leftEdge.value
                val right = size.width * rightEdge.value
                val future = size.width * span.fraction(span.latest)

                // Hour lines every two hours, on the hour in local time.
                var tick = span.start.toLocalDateTime(format.zone).let { local ->
                    span.start + ((60 - local.minute) % 60).minutes
                }
                while (tick < span.end) {
                    val x = size.width * span.fraction(tick)
                    if (tick.toLocalDateTime(format.zone).hour % 2 == 0) {
                        drawLine(Palette.CardLine, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                    }
                    tick += 1.hours
                }

                drawRect(color.copy(alpha = glow), Offset(left, 0f), Size(right - left, size.height))
                if (future < size.width) {
                    drawRect(Palette.Scrim, Offset(future, 0f), Size(size.width - future, size.height))
                }

                val readings = heartRate.filterNotNull()
                if (readings.size >= 2) {
                    val lo = readings.min() - 4f
                    val hi = readings.max() + 4f
                    val pad = 14.dp.toPx()
                    val path = Path()
                    var pen = false
                    for (start in heartRate.indices step 5) {
                        val step = (start until minOf(start + 5, heartRate.size)).mapNotNull { heartRate[it] }
                        if (step.isEmpty()) {
                            pen = false
                            continue
                        }
                        val x = size.width * start / heartRate.size
                        val y = pad + (size.height - pad * 2) * (1 - (step.average().toFloat() - lo) / (hi - lo))
                        if (pen) path.lineTo(x, y) else path.moveTo(x, y)
                        pen = true
                    }
                    drawPath(path, Palette.Faint.copy(alpha = 0.75f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }

                for ((x, handle) in listOf(left to Handle.START, right to Handle.END)) {
                    val lit = handle == active
                    val scale = if (handle == Handle.START) startGrow else endGrow
                    val stroke = (if (lit) 3 else 2).dp.toPx()
                    drawLine(if (lit) Palette.White else color, Offset(x, 0f), Offset(x, size.height), stroke)
                    val knob = Size(18.dp.toPx() * scale, 30.dp.toPx() * scale)
                    val top = (size.height - knob.height) / 2
                    drawRoundRect(if (lit) Palette.White else color, Offset(x - knob.width / 2, top), knob, CornerRadius(knob.width / 2))
                    for (row in -1..1) {
                        val y = size.height / 2 + row * 5.dp.toPx()
                        drawLine(Palette.BgBottom, Offset(x - 4.dp.toPx(), y), Offset(x + 4.dp.toPx(), y), 1.5.dp.toPx())
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        HourAxis(span)
        Spacer(Modifier.height(Space.sm))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${if (active == Handle.START) startLabel else endLabel}  ${format.time(if (active == Handle.START) window.first else window.second)}",
                style = label(12.sp, Palette.Dim),
                modifier = Modifier.weight(1f),
            )
            SmallButton("−1 min") {
                pinned = false
                move(active, (if (active == Handle.START) window.first else window.second) - 1.minutes, 1.minutes, tick = false)
            }
            Spacer(Modifier.width(Space.sm))
            SmallButton("+1 min") {
                pinned = false
                move(active, (if (active == Handle.START) window.first else window.second) + 1.minutes, 1.minutes, tick = false)
            }
        }
    }
}

/** One end's name and time. Selecting it points the one-minute buttons at that end. */
@Composable
private fun EndReadout(
    title: String,
    time: String,
    lit: Boolean,
    align: Alignment.Horizontal,
    modifier: Modifier,
    onSelect: () -> Unit,
) {
    Column(
        modifier
            .clip(Shapes.control)
            .selectable(selected = lit, role = Role.Tab, onClick = onSelect)
            .padding(vertical = 4.dp),
        horizontalAlignment = align,
    ) {
        Text(title, style = caps(9.sp, if (lit) Palette.White else Palette.Faint))
        Spacer(Modifier.height(2.dp))
        Text(time, style = number(24.sp, if (lit) Palette.White else Palette.Dim), maxLines = 1)
    }
}

/** Times under the track at the start, the middle and the end of the span. */
@Composable
private fun HourAxis(span: EditSpan) {
    val format = LocalTimeFormat.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        for (fraction in listOf(0f, 0.5f, 1f)) {
            Text(
                format.time(span.at(fraction)),
                style = label(10.sp, Palette.Faint),
                textAlign = TextAlign.Center,
            )
        }
    }
}

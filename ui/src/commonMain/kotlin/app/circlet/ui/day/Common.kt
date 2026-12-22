package app.circlet.ui.day

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.clickable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.time.Clock
import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.DaySummary
import app.circlet.core.LinkState
import app.circlet.core.StrapState
import app.circlet.ui.design.EaseOutCubic
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.IconButton
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Space
import app.circlet.ui.design.caps
import app.circlet.ui.design.dateTitle
import app.circlet.ui.design.label
import app.circlet.ui.design.narrowDay
import app.circlet.ui.design.number
import app.circlet.ui.design.pressable
import kotlin.math.roundToInt
import kotlinx.datetime.LocalDate

/** The scrolling body every tab and pushed screen shares: one column of cards. */
@Composable
fun ScreenColumn(
    modifier: Modifier = Modifier,
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = Space.screen),
        verticalArrangement = Arrangement.spacedBy(Space.cardGap),
    ) {
        content()
        Spacer(Modifier.height(Space.lg + app.circlet.ui.LocalBottomInset.current))
    }
}

/**
 * Title bar for a detail or pushed screen. A null [onBack] leaves the back slot empty;
 * [action] fills the slot opposite it with one touch-sized control.
 */
@Composable
fun DetailHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconButton(Glyph.ChevronLeft, "Back", onClick = onBack) else Spacer(Modifier.size(Space.touch))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title.uppercase(), style = caps(12.sp))
            if (subtitle != null) Text(subtitle, style = label(10.sp, Palette.Faint))
        }
        if (action != null) action() else Spacer(Modifier.width(Space.touch))
    }
}

/** How far a sideways drag has to go before it changes the day. */
private val SwipeDistance = 84.dp

/** Swiping the screen sideways moves a day: right for the day before, left for the day after. Charts are read by holding first, so they still scrub. */
fun Modifier.swipeDays(isToday: Boolean, onShift: (Long) -> Unit): Modifier = pointerInput(isToday) {
    var travelled = 0f
    detectHorizontalDragGestures(
        onDragStart = { travelled = 0f },
        onHorizontalDrag = { _, amount -> travelled += amount },
        onDragEnd = {
            if (travelled > SwipeDistance.toPx()) onShift(-1)
            else if (travelled < -SwipeDistance.toPx() && !isToday) onShift(1)
        },
    )
}

/** The bar of a screen about one day: what it is, and the day with arrows to the ones beside it. */
@Composable
fun DayHeader(
    title: String,
    date: LocalDate,
    today: LocalDate,
    onBack: (() -> Unit)?,
    onShift: (Long) -> Unit,
    action: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        DetailHeader(title, onBack = onBack, action = action)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton(Glyph.ChevronLeft, "Previous day", Palette.Dim) { onShift(-1) }
            Text(dateTitle(date, today), style = label(13.sp, Palette.White), textAlign = TextAlign.Center, modifier = Modifier.width(120.dp))
            val more = date < today
            IconButton(Glyph.ChevronRight, "Next day", if (more) Palette.Dim else Palette.Ghost, enabled = more) { onShift(1) }
        }
    }
}

/** Home's bar: profile avatar, swipeable animated date pill, and sleek strap battery pill. */
@Composable
fun TopBar(
    date: LocalDate,
    today: LocalDate,
    strap: StrapState,
    onShift: (Long) -> Unit,
    onProfile: () -> Unit,
    onStrap: () -> Unit,
    refreshing: Boolean = false,
    onSync: () -> Unit = {},
    onPickDay: () -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(50.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(Space.touch)
                .clip(CircleShape)
                .pressable(pressedScale = 0.90f, role = Role.Button, onClickLabel = "Profile", onClick = onProfile),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xFF8A4BFF), Color(0xFF5D22DF))))
                    .border(1.dp, Palette.Ghost, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Glyph.Person, Palette.OnColor, 17.dp) }
        }
        Spacer(Modifier.weight(1f))
        var dragAccum by remember { mutableFloatStateOf(0f) }
        Row(
            Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Palette.Inset)
                .border(1.dp, Palette.CardRim, RoundedCornerShape(10.dp))
                .pointerInput(date, today) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccum = 0f },
                        onHorizontalDrag = { _, amount -> dragAccum += amount },
                        onDragEnd = {
                            if (dragAccum > 42f) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onShift(-1)
                            } else if (dragAccum < -42f && date < today) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onShift(1)
                            }
                            dragAccum = 0f
                        },
                    )
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(Glyph.ChevronLeft, "Previous day", modifier = Modifier.size(34.dp)) { onShift(-1) }
            Box(
                Modifier
                    .height(26.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Palette.Chip)
                    .pressable(role = Role.Button, onClickLabel = "Pick a day", onClick = onPickDay)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = date,
                    transitionSpec = {
                        val forward = targetState > initialState
                        val offset = { full: Int -> if (forward) full / 2 else -full / 2 }
                        (slideInHorizontally(tween(200, easing = EaseOutCubic), offset) + fadeIn(tween(180)))
                            .togetherWith(slideOutHorizontally(tween(160)) { -offset(it) } + fadeOut(tween(120)))
                    },
                    label = "dateTitle",
                ) { shownDate ->
                    Text(dateTitle(shownDate, today).uppercase(), style = caps(10.sp), maxLines = 1)
                }
            }
            IconButton(
                Glyph.ChevronRight,
                "Next day",
                tint = if (date < today) Palette.White else Palette.Ghost,
                enabled = date < today,
                modifier = Modifier.size(34.dp),
            ) { onShift(1) }
        }
        Spacer(Modifier.weight(1f))
        syncMark(strap, refreshing)?.let { SyncIcon(it, strap, onSync) }
        StrapBatteryPill(strap, onStrap)
    }
}

/** Turning arrows while the strap syncs; amber arrows that retry when the last sync broke off. */
@Composable
private fun SyncIcon(mark: SyncMark, strap: StrapState, onSync: () -> Unit) {
    val now by produceState(Clock.System.now(), strap.lastSync) {
        while (true) {
            value = Clock.System.now()
            delay(30_000)
        }
    }
    val syncing = mark == SyncMark.SYNCING
    val spin = rememberInfiniteTransition(label = "sync")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "syncAngle")
    val description = syncDescription(mark, strap, now)
    Box(
        Modifier
            .size(Space.touch)
            .clip(CircleShape)
            .clickable(enabled = !syncing, role = Role.Button, onClickLabel = "Retry sync", onClick = onSync)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Glyph.Sync,
            if (syncing) Palette.White else Palette.Warn,
            18.dp,
            Modifier.graphicsLayer { rotationZ = if (syncing) angle else 0f },
        )
    }
}

/** WHOOP-style sleek battery capsule with live charge fill bar and connection status. */
@Composable
private fun StrapBatteryPill(strap: StrapState, onClick: () -> Unit) {
    val connected = strap.link == LinkState.CONNECTED
    val percent = strap.batteryPercent?.roundToInt()
    val fill by animateFloatAsState(
        targetValue = if (connected && percent != null) (percent / 100f).coerceIn(0.05f, 1f) else 0f,
        animationSpec = tween(420, easing = EaseOutCubic),
        label = "batteryFill",
    )
    val levelColor = when {
        !connected -> Palette.Faint
        strap.charging == true -> Palette.Teal
        (percent ?: 100) < 20 -> Palette.Danger
        else -> Palette.Teal
    }
    Row(
        Modifier
            .height(Space.touch)
            .clip(RoundedCornerShape(12.dp))
            .pressable(pressedScale = 0.92f, role = Role.Button, onClickLabel = "Strap status", onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (connected && percent != null) {
            Text(
                "$percent%",
                style = number(11.5.sp, if (percent < 20) Palette.Danger else Palette.White),
            )
            Spacer(Modifier.width(6.dp))
        }
        Canvas(Modifier.size(width = 24.dp, height = 13.dp)) {
            val bodyW = size.width - 3.dp.toPx()
            val bodyH = size.height
            val strokeW = 1.4.dp.toPx()
            val radius = CornerRadius(3.5.dp.toPx())
            // Outer battery shell
            drawRoundRect(
                color = if (connected) Palette.White.copy(alpha = 0.85f) else Palette.Faint,
                topLeft = Offset(strokeW / 2, strokeW / 2),
                size = Size(bodyW - strokeW, bodyH - strokeW),
                cornerRadius = radius,
                style = Stroke(strokeW),
            )
            // Positive terminal nub
            val nubH = bodyH * 0.42f
            drawRoundRect(
                color = if (connected) Palette.White.copy(alpha = 0.75f) else Palette.Faint,
                topLeft = Offset(bodyW + 1.dp.toPx(), (bodyH - nubH) / 2f),
                size = Size(2.dp.toPx(), nubH),
                cornerRadius = CornerRadius(1.dp.toPx()),
            )
            // Animated inner fill bar
            if (fill > 0f) {
                val pad = 2.4.dp.toPx()
                val innerW = (bodyW - pad * 2) * fill
                drawRoundRect(
                    color = levelColor,
                    topLeft = Offset(pad, pad),
                    size = Size(innerW.coerceAtLeast(2.dp.toPx()), bodyH - pad * 2),
                    cornerRadius = CornerRadius(1.8.dp.toPx()),
                )
            }
        }
    }
}

/** A mean worth showing: two or more real values. */
fun average(values: List<Double>): Double? = if (values.size >= 2) values.average() else null

fun List<DaySummary>.dayLabels(): List<String> = map { it.date.narrowDay() }

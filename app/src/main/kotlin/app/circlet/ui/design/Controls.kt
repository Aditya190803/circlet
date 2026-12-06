package app.circlet.ui.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The one filled button on a screen. [danger] is for the confirming step of a destructive action. */
@Composable
fun PrimaryButton(
    text: String,
    enabled: Boolean = true,
    loading: Boolean = false,
    danger: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val breath by breathing(0.5f)
    val active = enabled && !loading
    val bg by animateColorAsState(
        when {
            !enabled -> Palette.Button
            danger -> Palette.Danger
            else -> Palette.White
        },
        tween(180),
        label = "primaryBg",
    )
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(Shapes.pill)
            .background(bg)
            .pressable(enabled = active, pressedScale = 0.97f, role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text.uppercase(),
            style = caps(12.sp, if (enabled) Palette.BgBottom else Palette.Faint),
            textAlign = TextAlign.Center,
            modifier = Modifier.alpha(if (loading) breath else 1f),
        )
    }
}

/** A second action that sits beside or under the primary one. */
@Composable
fun SecondaryButton(
    text: String,
    enabled: Boolean = true,
    glyph: Glyph? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(Shapes.control)
            .background(Palette.Button)
            .border(1.dp, Palette.CardRim, Shapes.control)
            .pressable(enabled = enabled, pressedScale = 0.97f, role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (enabled) Palette.White else Palette.Faint
        if (glyph != null) Icon(glyph, tint, 15.dp, Modifier.padding(end = 7.dp))
        Text(text.uppercase(), style = caps(10.5.sp, tint), textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
    }
}

/** Text-only action. Pass [Palette.Danger] for a destructive one. */
@Composable
fun QuietButton(
    text: String,
    color: Color = Palette.Dim,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = Space.touch)
            .clip(Shapes.control)
            .pressable(enabled = enabled, pressedScale = 0.97f, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text.uppercase(), style = caps(11.sp, if (enabled) color else Palette.Faint), textAlign = TextAlign.Center) }
}

/** The compact filled button at the end of a row, such as ALLOW. */
@Composable
fun SmallButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = Space.touch)
            .clip(Shapes.pill)
            .pressable(enabled = enabled, pressedScale = 0.94f, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text.uppercase(),
            style = caps(11.sp, if (enabled) Palette.BgBottom else Palette.Faint),
            modifier = Modifier
                .clip(Shapes.pill)
                .background(if (enabled) Palette.White else Palette.Button)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

/** A row of mutually exclusive choices with a spring-gliding selection pill. */
@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onSelect: (Int) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val safeSelected = selected.coerceIn(0, (options.size - 1).coerceAtLeast(0))
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(Shapes.control)
            .background(Color(0xFF21272B))
            .border(1.dp, Palette.WellEdge, Shapes.control)
            .padding(3.dp),
    ) {
        val count = options.size.coerceAtLeast(1)
        val slotWidth = maxWidth / count
        val pillOffset by animateDpAsState(
            targetValue = slotWidth * safeSelected,
            animationSpec = springGlide(),
            label = "segmentSlide",
        )
        // Sliding pill highlight
        Box(
            Modifier
                .offset(x = pillOffset)
                .width(slotWidth)
                .fillMaxHeight()
                .clip(Shapes.tile)
                .background(Palette.Chip)
                .border(1.dp, Palette.CardRim, Shapes.tile),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { index, option ->
                val on = index == safeSelected
                val textColor by animateColorAsState(if (on) Palette.White else Palette.Faint, tween(180), label = "segText")
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(Shapes.tile)
                        .selectable(
                            selected = on,
                            enabled = enabled,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.RadioButton,
                        ) {
                            if (!on) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(index)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) { Text(option.uppercase(), style = caps(11.sp, textColor), maxLines = 1) }
            }
        }
    }
}

/** A tag the user can switch on and off, or a filter. */
@Composable
fun Chip(
    text: String,
    selected: Boolean,
    glyph: Glyph? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val bg by animateColorAsState(if (selected) Palette.White else Color(0xFF292E30), tween(180), label = "chipBg")
    val tint by animateColorAsState(if (selected) Palette.BgBottom else Palette.Dim, tween(180), label = "chipTint")
    Box(
        Modifier
            .heightIn(min = Space.touch)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(Shapes.pill)
            .toggleable(value = selected, enabled = enabled, role = Role.Checkbox) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .clip(Shapes.pill)
                .background(bg)
                .border(1.dp, if (selected) Color.Transparent else Palette.WellEdge, Shapes.pill)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (glyph != null) Icon(glyph, tint, 16.dp, Modifier.padding(end = 8.dp), filled = selected)
            Text(text.uppercase(), style = caps(10.5.sp, tint))
        }
    }
}

@Composable
fun Toggle(checked: Boolean, description: String, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val track by animateColorAsState(if (checked) Palette.Teal else Palette.StrainTarget, tween(220), label = "track")
    val thumb by animateDpAsState(if (checked) 21.dp else 3.dp, animationSpec = springSnappy(), label = "thumb")
    Box(
        Modifier
            .size(width = 56.dp, height = Space.touch)
            .alpha(if (enabled) 1f else 0.5f)
            .toggleable(
                value = checked,
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
            ) { next ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onChange(next)
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = 44.dp, height = 26.dp)
                .clip(Shapes.pill)
                .background(track)
                .border(1.dp, Color(0x1AFFFFFF), Shapes.pill),
        ) {
            Box(
                Modifier
                    .offset(x = thumb, y = 3.dp)
                    .size(20.dp)
                    .clip(Shapes.pill)
                    .background(Palette.White),
            )
        }
    }
}

/** A named value the user types, with the entry box at the end of the row. */
@Composable
fun Field(
    name: String,
    value: String,
    hint: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    maxLength: Int = 5,
    onChange: (String) -> Unit,
) {
    Row(
        Modifier
            .heightIn(min = 60.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name.uppercase(), style = caps(10.sp))
            if (hint != null) Text(hint, style = body(12.sp, if (isError) Palette.Warn else Palette.Faint), modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = value,
            onValueChange = { text -> if (text.length <= maxLength) onChange(text.filter { it.isDigit() || it == '.' }) },
            enabled = enabled,
            singleLine = true,
            textStyle = number(20.sp).copy(textAlign = TextAlign.End),
            cursorBrush = SolidColor(Palette.Teal),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier
                .width(96.dp)
                .heightIn(min = Space.touch)
                .clip(Shapes.chip)
                .border(1.dp, if (isError) Palette.Warn else Color(0x38FFFFFF), Shapes.chip)
                .padding(horizontal = 12.dp, vertical = 11.dp)
                .semantics { contentDescription = name },
        )
    }
}

/** A full-width line of free text, such as a name or a note. */
@Composable
fun TextEntry(
    value: String,
    description: String,
    placeholder: String = "",
    maxLength: Int = 24,
    enabled: Boolean = true,
    onChange: (String) -> Unit,
) {
    BasicTextField(
        value = value,
        onValueChange = { if (it.length <= maxLength) onChange(it) },
        enabled = enabled,
        singleLine = true,
        textStyle = title(16.sp),
        cursorBrush = SolidColor(Palette.Teal),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = description },
        decorationBox = { inner ->
            Box(
                Modifier
                    .heightIn(min = 50.dp)
                    .clip(Shapes.control)
                    .border(1.dp, Color(0x38FFFFFF), Shapes.control)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Text(placeholder, style = title(16.sp, Palette.Faint))
                inner()
            }
        },
    )
}

/** A panel that rises from the bottom for one short task or a confirmation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.Card,
        contentColor = Palette.White,
        scrimColor = Palette.Scrim,
        shape = Shapes.sheet,
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(Shapes.pill)
                    .background(Palette.Ghost),
            )
        },
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)) {
            Text(title, style = title(19.sp))
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

/** A live status dot with an expanding radar pulse halo when [active]. */
@Composable
fun LiveDot(color: Color, active: Boolean) {
    val pulse = rememberInfiniteTransition(label = "liveDot")
    val ringScale by pulse.animateFloat(
        initialValue = 0.7f,
        targetValue = 2.1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = EaseOutCubic), RepeatMode.Restart),
        label = "ringScale",
    )
    val ringAlpha by pulse.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1500, easing = EaseOutCubic), RepeatMode.Restart),
        label = "ringAlpha",
    )
    Canvas(Modifier.size(12.dp)) {
        val core = 3.2.dp.toPx()
        if (active) {
            drawCircle(color.copy(alpha = ringAlpha), radius = core * ringScale)
        }
        drawCircle(color, radius = core)
    }
}

/** Thin bar that sweeps while work of unknown length is running. */
@Composable
fun Sweep(color: Color, modifier: Modifier = Modifier) {
    val move = rememberInfiniteTransition(label = "sweep")
    val x by move.animateFloat(-0.35f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing)), label = "x")
    Canvas(
        modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(Shapes.bar)
            .background(Palette.Track),
    ) {
        drawRect(color, Offset(size.width * x, 0f), Size(size.width * 0.35f, size.height))
    }
}

/** Segments for a count that is known: steps of a flow, nights of calibration. */
@Composable
fun ProgressSteps(done: Int, total: Int, color: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(total) { i ->
            val segColor by animateColorAsState(if (i < done) color else Palette.Track, tween(280), label = "step")
            Box(
                Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(Shapes.bar)
                    .background(segColor),
            )
        }
    }
}

/** A short line that appears above the navigation bar and goes away by itself. */
@Composable
fun MessageBar(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(horizontal = Space.screen, vertical = Space.sm)
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .clip(Shapes.control)
            .background(Palette.CardRaised)
            .border(1.dp, Palette.CardRim, Shapes.control)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) { Text(text, style = body(14.sp, Palette.White)) }
}

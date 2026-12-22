package app.circlet.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.onDay
import kotlinx.datetime.plus
import kotlinx.datetime.yearMonth

private val WheelRow = 44.dp
private const val LOOPS = 400

/** A column of values that spins under a fixed window and settles on one. It wraps round when [loop] is set. */
@Composable
fun Wheel(
    options: List<String>,
    selected: Int,
    description: String,
    width: Dp = 72.dp,
    loop: Boolean = true,
    onSelect: (Int) -> Unit,
) {
    val count = options.size
    val turns = if (loop) LOOPS else 1
    val start = (if (loop) count * (LOOPS / 2) else 0) + selected
    val list = rememberLazyListState(initialFirstVisibleItemIndex = start)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val report by rememberUpdatedState(onSelect)
    val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { WheelRow.toPx() }
    val centre by remember {
        derivedStateOf { list.firstVisibleItemIndex + (list.firstVisibleItemScrollOffset / rowPx).roundToInt() }
    }
    LaunchedEffect(list) {
        snapshotFlow { centre }.drop(1).collect {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            report(it.mod(count))
        }
    }
    LazyColumn(
        state = list,
        flingBehavior = rememberSnapFlingBehavior(list),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(width)
            .height(WheelRow * 3)
            .clearAndSetSemantics {
                contentDescription = description
                stateDescription = options[centre.mod(count)]
                progressBarRangeInfo = ProgressBarRangeInfo(centre.mod(count).toFloat(), 0f..(count - 1).toFloat(), count - 2)
                setProgress { target ->
                    scope.launch { list.scrollToItem(centre - centre.mod(count) + target.roundToInt().coerceIn(0, count - 1)) }
                    true
                }
            },
    ) {
        item { Spacer(Modifier.height(WheelRow)) }
        items(count * turns) { index ->
            val far = abs(index - centre)
            Box(Modifier.width(width).height(WheelRow), contentAlignment = Alignment.Center) {
                Text(
                    options[index.mod(count)],
                    style = number(if (far == 0) 28.sp else 21.sp, if (far == 0) Palette.White else Palette.Faint),
                    modifier = Modifier.alpha(if (far > 1) 0.4f else 1f),
                )
            }
        }
        item { Spacer(Modifier.height(WheelRow)) }
    }
}

/** A clock time on wheels, in the user's 12 or 24 hour style. */
@Composable
fun TimeWheel(time: LocalTime, onChange: (LocalTime) -> Unit) {
    val twentyFourHour = LocalTimeFormat.current.twentyFourHour
    var hour by remember { mutableStateOf(time.hour) }
    var minute by remember { mutableStateOf(time.minute) }
    fun tell() = onChange(LocalTime(hour, minute))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(WheelRow)
                .clip(Shapes.control)
                .background(Palette.Inset)
                .border(1.dp, Palette.WellEdge, Shapes.control),
        )
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (twentyFourHour) {
                Wheel((0..23).map { "%02d".format(it) }, hour, "Hour") { hour = it; tell() }
            } else {
                Wheel((0..11).map { if (it == 0) "12" else "$it" }, hour % 12, "Hour") { hour = it + if (hour >= 12) 12 else 0; tell() }
            }
            Text(":", style = number(26.sp))
            Wheel((0..59).map { "%02d".format(it) }, minute, "Minute") { minute = it; tell() }
            if (!twentyFourHour) {
                Wheel(listOf("AM", "PM"), if (hour >= 12) 1 else 0, "AM or PM", loop = false) { hour = hour % 12 + it * 12; tell() }
            }
        }
    }
}

/** A month to pick a day from. Days after [today] cannot be picked. */
@Composable
fun DaySheet(title: String, selected: LocalDate, today: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    var month by remember { mutableStateOf(selected.yearMonth) }
    Sheet(title, onDismiss) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(Glyph.ChevronLeft, "Previous month") { month = month.minus(1, DateTimeUnit.MONTH) }
            Text(
                DatePattern("MMMM yyyy", defaultLocale()).format(month),
                style = title(16.sp), textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
            )
            val more = month < today.yearMonth
            IconButton(Glyph.ChevronRight, "Next month", tint = if (more) Palette.White else Palette.Ghost, enabled = more) {
                month = month.plus(1, DateTimeUnit.MONTH)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach {
                Text(
                    it.displayName(DayNameStyle.NARROW, defaultLocale()),
                    style = label(11.sp, Palette.Faint), textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
            }
        }
        for (week in month.weeks()) {
            Row(Modifier.fillMaxWidth()) {
                for (day in week) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (day == null) Spacer(Modifier.size(Space.touch))
                        else MonthCell(
                            day.day, null, Palette.Teal, selected = day == selected, today = day == today, enabled = day <= today,
                        ) { onPick(day) }
                    }
                }
            }
        }
        if (selected != today) {
            Spacer(Modifier.height(Space.sm))
            SecondaryButton("Go to today", glyph = Glyph.Calendar) { onPick(today) }
        }
    }
}

private fun YearMonth.weeks(): List<List<LocalDate?>> {
    val blanks = List<LocalDate?>(firstDay.dayOfWeek.isoDayNumber - 1) { null }
    return (blanks + (1..numberOfDays).map { onDay(it) }).chunked(7).map { it + List(7 - it.size) { null } }
}

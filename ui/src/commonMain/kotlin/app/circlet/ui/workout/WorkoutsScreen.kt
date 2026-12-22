package app.circlet.ui.workout

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.circlet.core.Activity
import app.circlet.core.Sport
import app.circlet.ui.LocalMessenger
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.design.BackHandler
import app.circlet.ui.design.Chip
import app.circlet.ui.design.DaySheet
import app.circlet.ui.design.EmptyState
import app.circlet.ui.design.ErrorState
import app.circlet.ui.design.Figure
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.IconButton
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.Segmented
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.Space
import app.circlet.ui.design.TimeFormat
import app.circlet.ui.design.TimeWheel
import app.circlet.ui.design.body
import app.circlet.ui.design.dateTitle
import app.circlet.ui.design.decimal
import app.circlet.ui.design.glyph
import app.circlet.ui.design.label
import app.circlet.ui.design.title
import app.circlet.ui.state.Loadable
import app.circlet.ui.state.containerViewModel
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn

/** Every activity, newest day first. Hold one to select it and merge it with its neighbours. */
@Composable
fun WorkoutsScreen(onBack: () -> Unit, onOpenActivity: (String, LocalDate) -> Unit, onStartWorkout: () -> Unit) {
    val vm = containerViewModel { container, _ -> WorkoutsViewModel(container.metrics, container.workouts, container.time) }
    val state by vm.state.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    val format = LocalTimeFormat.current
    val today = Clock.System.todayIn(format.zone)
    var logging by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }
    val page = (state as? Loadable.Ready)?.value
    val selecting = page != null && page.selected.isNotEmpty()
    BackHandler(selecting) { vm.clearSelection() }

    Column(Modifier.fillMaxSize()) {
        DetailHeader(
            if (selecting) "${page?.selected?.size} selected" else "Activities",
            onBack = if (selecting) vm::clearSelection else onBack,
            action = { if (!selecting) IconButton(Glyph.Plus, "Add a past activity") { logging = true } },
        )
        // An activity put back or added above what is showing would otherwise arrive out of sight.
        val list = rememberLazyListState()
        val newest = page?.days?.firstOrNull()?.activities?.firstOrNull()?.id
        LaunchedEffect(newest) { if (list.firstVisibleItemIndex <= 2) list.animateScrollToItem(0) }
        LazyColumn(
            Modifier.weight(1f),
            state = list,
            contentPadding = PaddingValues(horizontal = Space.screen, vertical = Space.sm),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (val current = state) {
                Loadable.Loading -> items(4) { Skeleton(Modifier.fillMaxWidth().height(64.dp).clip(Shapes.card)) }
                is Loadable.Failed -> item { ErrorState(current.message, onRetry = null) }
                is Loadable.Ready -> {
                    if (current.value.days.isEmpty()) item {
                        EmptyState(
                            Glyph.Run, "No activities yet",
                            "Activities you start, and ones the strap detects while you move, are listed here. Use the plus to add one from the past.",
                        )
                    }
                    for (day in current.value.days) {
                        item(key = day.date.toString()) {
                            Text(dateTitle(day.date, today), style = title(15.sp), modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
                        }
                        items(day.activities, key = { it.id }) { activity ->
                            ActivityRow(
                                activity, format, selecting, activity.id in current.value.selected,
                                onOpen = { onOpenActivity(activity.id, day.date) },
                                onSelect = { vm.toggle(activity.id) },
                            )
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = Space.screen, vertical = 12.dp)) {
            if (selecting) {
                if (page?.mergeable != true) {
                    Text(
                        "Pick two or more that follow each other on the same day, no more than ten minutes apart.",
                        style = body(13.sp, Palette.Faint), modifier = Modifier.padding(bottom = 10.dp),
                    )
                }
                PrimaryButton("Merge", enabled = page?.mergeable == true, onClick = vm::merge)
            } else {
                PrimaryButton("Start an activity", onClick = onStartWorkout)
            }
        }
    }
    if (logging) {
        LogSheet(today, format, onDismiss = { logging = false }) { sport, start, end ->
            vm.log(sport, start, end)
            logging = false
        }
    }
}

@Composable
private fun ActivityRow(activity: Activity, format: TimeFormat, selecting: Boolean, selected: Boolean, onOpen: () -> Unit, onSelect: () -> Unit) {
    val name = activity.sport.label()
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clip(Shapes.card)
            .background(if (selected) Palette.CardRaised else Palette.Card)
            .semantics { this.selected = selected }
            .combinedClickable(
                role = Role.Button,
                onClickLabel = if (selecting) "Select $name" else "Open $name",
                onLongClickLabel = "Select $name to merge",
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSelect()
                },
                onClick = if (selecting) onSelect else onOpen,
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(if (selected) Glyph.Check else activity.sport.glyph(), tint = if (selected) Palette.Teal else Palette.Dim, size = 22.dp)
        Column(Modifier.weight(1f)) {
            Text(name, style = label(14.sp, Palette.White))
            Text(
                "${timeRange(activity.start, activity.end, format)}, ${durationText(activity.start, activity.end)}",
                style = body(12.sp, Palette.Faint),
            )
        }
        Figure(value = activity.strain.value?.decimal(), caption = "Strain", alignEnd = true)
    }
}

/** Adds an activity from the past: which, which day, and when it started and ended. */
@Composable
private fun LogSheet(today: LocalDate, format: TimeFormat, onDismiss: () -> Unit, onSave: (Sport, Instant, Instant) -> Unit) {
    val now = remember { Clock.System.now() }
    val before = remember { (now - 1.hours).toLocalDateTime(format.zone) }
    var sport by remember { mutableStateOf<Sport?>(null) }
    var date by remember { mutableStateOf(before.date) }
    var start by remember { mutableStateOf(LocalTime(before.hour, before.minute)) }
    var end by remember { mutableStateOf(now.toLocalDateTime(format.zone).let { LocalTime(it.hour, it.minute) }) }
    var editingEnd by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val startAt = date.atTime(start).toInstant(format.zone)
    // An end earlier on the clock than the start is the next morning.
    val endAt = (if (end <= start) date.plus(1, DateTimeUnit.DAY) else date).atTime(end).toInstant(format.zone)
    val problem = timeProblem(startAt, endAt, now)
    Sheet("Add a past activity", onDismiss) {
        val chosen = sport
        if (chosen == null) {
            SportGrid { sport = it }
            return@Sheet
        }
        ListRow("Activity", chosen.glyph(), value = chosen.label(), onClick = { sport = null })
        ListRow("Day", Glyph.Calendar, value = dateTitle(date, today), onClick = { picking = true })
        Spacer(Modifier.height(8.dp))
        Segmented(listOf("Start  ${format.time(startAt)}", "End  ${format.time(endAt)}"), if (editingEnd) 1 else 0) { editingEnd = it == 1 }
        Spacer(Modifier.height(8.dp))
        key(editingEnd) {
            TimeWheel(if (editingEnd) end else start) { if (editingEnd) end = it else start = it }
        }
        Text(
            problem?.sentence() ?: "Lasted ${durationText(startAt, endAt)}. Strain and heart rate come from what the strap recorded then.",
            style = body(13.sp, if (problem == null) Palette.Dim else Palette.Warn),
            modifier = Modifier.padding(vertical = 10.dp),
        )
        PrimaryButton("Add activity", enabled = problem == null) { onSave(chosen, startAt, endAt) }
    }
    if (picking) DaySheet("Which day?", date, today, onDismiss = { picking = false }) { date = it; picking = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SportGrid(onPick: (Sport) -> Unit) {
    Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (sport in Sport.entries) Chip(sport.label(), selected = false, glyph = sport.glyph()) { onPick(sport) }
        }
    }
}

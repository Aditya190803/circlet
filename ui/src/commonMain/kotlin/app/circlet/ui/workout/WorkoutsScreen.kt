package app.circlet.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.circlet.core.Activity
import app.circlet.core.Sport
import app.circlet.ui.LocalMessenger
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.design.AbsentDash
import app.circlet.ui.design.BackHandler
import app.circlet.ui.design.Chip
import app.circlet.ui.design.DaySheet
import app.circlet.ui.design.Divider
import app.circlet.ui.design.EmptyState
import app.circlet.ui.design.ErrorState
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.SecondaryButton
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
import app.circlet.ui.design.number
import app.circlet.ui.design.pressable
import app.circlet.ui.design.title
import app.circlet.ui.state.Loadable
import app.circlet.ui.state.containerViewModel
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn

/** Every activity, week by week, under a chart of the last four. Hold one, or tap Select, to merge it with its neighbours. */
@Composable
fun WorkoutsScreen(onBack: () -> Unit, onOpenActivity: (String, LocalDate) -> Unit, onStartWorkout: () -> Unit) {
    val vm = containerViewModel { container, _ -> WorkoutsViewModel(container.metrics, container.workouts, container.time) }
    val state by vm.state.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    val format = LocalTimeFormat.current
    val today = Clock.System.todayIn(format.zone)
    val scope = rememberCoroutineScope()
    var logging by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }
    val page = (state as? Loadable.Ready)?.value
    val selected = page?.selected
    val sports = remember(page?.days) { sportsByCount(page?.days.orEmpty()) }
    // A sport whose last activity has gone falls back to all of them, and stays there if the activity is put back.
    val sport = sports.firstOrNull { it.name == picked }
    LaunchedEffect(page != null, sport) { if (page != null && sport == null) picked = null }
    val weeks = remember(page?.days, sport) { weeksOf(page?.days.orEmpty(), sport) }
    BackHandler(selected != null) { vm.clearSelection() }

    Column(Modifier.fillMaxSize()) {
        DetailHeader(
            if (selected != null) "${selected.size} selected" else "Activities",
            onBack = if (selected != null) vm::clearSelection else onBack,
            action = if (selected == null && sports.isNotEmpty()) {
                @Composable { SelectAction(vm::startSelecting) }
            } else {
                null
            },
        )
        // An activity put back or added above what is showing would otherwise arrive out of sight.
        val list = rememberLazyListState()
        val newest = page?.days?.firstOrNull()?.activities?.firstOrNull()?.id
        LaunchedEffect(newest) { if (list.firstVisibleItemIndex <= 2) list.animateScrollToItem(0) }
        if (sports.size > 1) {
            SportTabs(sports, sport) {
                if (it != sport) vm.dropPicks()
                picked = it?.name
                scope.launch { list.scrollToItem(0) }
            }
        }
        LazyColumn(
            Modifier.weight(1f),
            state = list,
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = Space.lg),
        ) {
            when (val current = state) {
                Loadable.Loading -> items(4) { Skeleton(Modifier.fillMaxWidth().padding(top = 12.dp).height(56.dp).clip(Shapes.tile)) }
                is Loadable.Failed -> item { ErrorState(current.message, onRetry = null) }
                is Loadable.Ready -> {
                    if (weeks.isEmpty()) item {
                        EmptyState(
                            Glyph.Run, "No activities yet",
                            "Activities you start, and ones the strap detects while you move, are listed here. Use Add past for one from earlier.",
                        )
                    }
                    val chart = strainWeeks(weeks, today)
                    if (chart.any { week -> week.hardest.any { it != null } }) item(key = "chart") {
                        WeekStrainChart(chart, today, Modifier.padding(top = 14.dp))
                    }
                    for (week in weeks) {
                        item(key = week.start.toString()) { WeekHeading(week, today) }
                        for (day in week.days) {
                            items(day.activities, key = { it.id }) { activity ->
                                Column {
                                    Divider()
                                    ActivityRow(
                                        activity, rowDay(day.date, today), format, selected != null, activity.id in selected.orEmpty(),
                                        onOpen = { onOpenActivity(activity.id, day.date) },
                                        onSelect = { vm.toggle(activity.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Divider()
        Column(Modifier.background(Palette.BgBottom).padding(horizontal = 18.dp, vertical = 12.dp)) {
            if (selected != null) {
                if (page?.mergeable != true) {
                    Text(
                        "Pick two or more that follow each other on the same day, no more than ten minutes apart.",
                        style = body(13.sp), modifier = Modifier.padding(bottom = 10.dp),
                    )
                }
                PrimaryButton("Merge", enabled = page?.mergeable == true, onClick = vm::merge)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Add past", shape = Shapes.pill, modifier = Modifier.weight(1f).heightIn(min = 50.dp)) { logging = true }
                    PrimaryButton("Start activity", modifier = Modifier.weight(1.25f), onClick = onStartWorkout)
                }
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
private fun SelectAction(onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = Space.touch).clip(Shapes.tile).pressable(onClick = onClick).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text("Select", style = label(14.sp, Palette.White)) }
}

/** All, then every sport there is, most frequent first. A null [chosen] is All. */
@Composable
private fun SportTabs(sports: List<Sport>, chosen: Sport?, onPick: (Sport?) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        for (sport in listOf<Sport?>(null) + sports) {
            val on = sport == chosen
            Column(
                Modifier
                    .width(IntrinsicSize.Max)
                    .selectable(selected = on, role = Role.Tab) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPick(sport)
                    },
            ) {
                Box(Modifier.heightIn(min = 45.dp), contentAlignment = Alignment.Center) {
                    Text(sport?.label() ?: "All", style = label(15.sp, if (on) Palette.White else Palette.Dim), maxLines = 1)
                }
                Box(Modifier.fillMaxWidth().height(3.dp).background(if (on) Palette.White else Color.Transparent))
            }
        }
    }
    Divider()
}

@Composable
private fun WeekHeading(week: ActivityWeek, today: LocalDate) {
    Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
        Text(weekTitle(week.start, today), style = title(18.sp), modifier = Modifier.weight(1f))
        Text(weekTotal(week.activities), style = body(14.sp), modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun ActivityRow(
    activity: Activity,
    day: String,
    format: TimeFormat,
    selecting: Boolean,
    selected: Boolean,
    onOpen: () -> Unit,
    onSelect: () -> Unit,
) {
    val name = activity.sport.label()
    val strain = activity.strain.value
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp)
            .semantics { if (selecting) this.selected = selected }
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
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        if (selecting) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(Shapes.pill)
                    .background(if (selected) Palette.Teal else Color.Transparent)
                    .border(1.5.dp, if (selected) Palette.Teal else Palette.Faint, Shapes.pill),
                contentAlignment = Alignment.Center,
            ) { if (selected) Icon(Glyph.Check, Palette.BgBottom, 16.dp) }
        }
        Row(
            Modifier
                .size(width = 86.dp, height = 42.dp)
                .clip(Shapes.tile)
                .then(if (strain != null) Modifier.background(Palette.StrainTile) else Modifier.border(1.dp, Palette.Ghost, Shapes.tile))
                .semantics(mergeDescendants = true) { contentDescription = if (strain == null) "No strain" else "Strain ${strain.decimal()}" },
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(activity.sport.glyph(), if (strain != null) Palette.OnColor else Palette.Dim, 21.dp)
            if (strain != null) Text(strain.decimal(), style = number(18.sp, Palette.OnColor)) else AbsentDash()
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = label(16.sp, Palette.White))
            Text("$day, ${durationText(activity.start, activity.end)}", style = body(14.sp))
        }
        Text(
            clockText(activity.start, format) + "\n" + clockText(activity.end, format),
            style = number(13.sp, Palette.Dim).copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, lineHeight = 19.sp),
        )
        Box(Modifier.size(width = 2.5.dp, height = 36.dp).clip(Shapes.bar).background(Palette.Strain))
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

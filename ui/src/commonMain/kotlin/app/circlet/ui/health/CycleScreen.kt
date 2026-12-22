package app.circlet.ui.health

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.circlet.core.CyclePhase
import app.circlet.core.CycleView
import app.circlet.core.MetricKind
import app.circlet.core.MetricsRepository
import app.circlet.core.Outcome
import app.circlet.core.RecordShelf
import app.circlet.core.TimeSource
import app.circlet.core.TrendPoint
import app.circlet.core.UserRecords
import app.circlet.core.cycleView
import app.circlet.core.phaseOn
import app.circlet.ui.LocalMessenger
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.DatePattern
import app.circlet.ui.design.DayNameStyle
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.IconButton
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Chip
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.Space
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.body
import app.circlet.ui.design.defaultLocale
import app.circlet.ui.design.displayName
import app.circlet.ui.design.label
import app.circlet.ui.design.number
import app.circlet.ui.design.title
import app.circlet.ui.design.words
import app.circlet.ui.state.containerViewModel
import app.circlet.ui.state.today
import app.circlet.ui.trends.format
import app.circlet.ui.trends.label
import app.circlet.ui.trends.monthGrid
import app.circlet.ui.trends.unit
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.yearMonth

private const val MONTHS_OF_READINGS = 180
private const val MIN_NIGHTS = 3
private val COMPARED = listOf(MetricKind.RECOVERY, MetricKind.RESTING_HEART_RATE, MetricKind.HRV, MetricKind.SKIN_TEMPERATURE, MetricKind.SLEEP_DURATION)

data class CycleUi(val today: LocalDate, val logged: Set<LocalDate>, val view: CycleView, val readings: Map<MetricKind, List<TrendPoint>>) {
    fun phase(date: LocalDate): CyclePhase? = phaseOn(date, logged, view.starts, view.length)

    /** The average of [kind] on the days of each phase, where there are enough of them. */
    fun averages(kind: MetricKind): Map<CyclePhase, Double> = readings[kind].orEmpty()
        .mapNotNull { point -> phase(point.date)?.let { phase -> point.value.value?.let { phase to it } } }
        .groupBy({ it.first }, { it.second }).filterValues { it.size >= MIN_NIGHTS }.mapValues { it.value.average() }
}

class CycleViewModel(metrics: MetricsRepository, private val records: UserRecords, time: TimeSource) : ViewModel() {
    private val today = time.today()
    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = messageChannel.receiveAsFlow()
    private val readings: Flow<Map<MetricKind, List<TrendPoint>>> = combine(
        COMPARED.map { metrics.observeTrend(it, today.minus(MONTHS_OF_READINGS, DateTimeUnit.DAY), today) },
    ) { series -> COMPARED.zip(series).toMap() }

    val state: StateFlow<CycleUi?> = combine(records.observe(RecordShelf.CYCLE), readings) { stored, found ->
        val logged = stored.keys.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
        CycleUi(today, logged, cycleView(logged, today), found)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun log(date: LocalDate, on: Boolean) {
        viewModelScope.launch {
            val result = records.put(RecordShelf.CYCLE, date.toString(), if (on) "1" else null)
            if (result is Outcome.Err) messageChannel.send(result.error.words())
        }
    }
}

private fun CyclePhase.words() = when (this) {
    CyclePhase.PERIOD -> "Period"
    CyclePhase.FOLLICULAR -> "Follicular"
    CyclePhase.OVULATORY -> "Ovulatory"
    CyclePhase.LUTEAL -> "Luteal"
}

private fun CyclePhase.color(): Color = when (this) {
    CyclePhase.PERIOD -> Palette.Danger
    CyclePhase.FOLLICULAR -> Palette.Neutral
    CyclePhase.OVULATORY -> Palette.Teal
    CyclePhase.LUTEAL -> Palette.Warn
}

/** A period log on a month, where the user is in the cycle, and how their readings differ by phase. */
@Composable
fun CycleScreen(onBack: () -> Unit) {
    val vm = containerViewModel { c, _ -> CycleViewModel(c.metrics, c.records, c.time) }
    val state by vm.state.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Cycle", onBack = onBack)
        ScreenColumn {
            val ui = state
            if (ui == null) {
                Skeleton(Modifier.fillMaxWidth().height(300.dp))
                return@ScreenColumn
            }
            Card { Now(ui) }
            PeriodCalendar(ui, vm::log)
            PhaseComparison(ui)
            Text(
                "Phases are counted from the dates you log and typical timing. They are estimates: do not rely on them for contraception or to confirm ovulation.",
                style = body(12.sp, Palette.Faint),
            )
        }
    }
}

@Composable
private fun Now(ui: CycleUi) {
    val view = ui.view
    val day = view.day
    if (day == null) {
        Text("Tap the days of your last period", style = title(17.sp))
        Text("Log two periods and Circlet can estimate the next one.", style = body(14.sp), modifier = Modifier.padding(top = 6.dp))
        return
    }
    Row(verticalAlignment = Alignment.Bottom) {
        Text("Day $day", style = number(34.sp), modifier = Modifier.weight(1f))
        view.phase?.let { Text("${it.words()} phase".replace("Period phase", "Period"), style = label(14.sp, it.color()), modifier = Modifier.padding(bottom = 6.dp)) }
    }
    val next = view.nextPeriod
    Text(
        when {
            next == null -> "Log one more period to estimate the next one."
            next >= ui.today -> "Next period around ${DatePattern("d MMMM", defaultLocale()).format(next)}, in ${ui.today.daysUntil(next)} days."
            else -> "Your period was expected around ${DatePattern("d MMMM", defaultLocale()).format(next)}."
        },
        style = body(14.sp),
    )
    view.length?.let { Text("Your cycle averages $it days.", style = body(13.sp, Palette.Faint)) }
}

@Composable
private fun PeriodCalendar(ui: CycleUi, onLog: (LocalDate, Boolean) -> Unit) {
    var month by remember { mutableStateOf(ui.today.yearMonth) }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(Glyph.ChevronLeft, "Previous month") { month = month.minus(1, DateTimeUnit.MONTH) }
            Text(DatePattern("MMMM yyyy", defaultLocale()).format(month), style = title(16.sp), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            val more = month < ui.today.yearMonth
            IconButton(Glyph.ChevronRight, "Next month", if (more) Palette.White else Palette.Ghost, enabled = more) { month = month.plus(1, DateTimeUnit.MONTH) }
        }
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach {
                Text(it.displayName(DayNameStyle.NARROW, defaultLocale()), style = label(11.sp, Palette.Faint), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        for (week in monthGrid(month).chunked(7)) {
            Row(Modifier.fillMaxWidth()) {
                for (date in week) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (date == null) Spacer(Modifier.size(Space.touch)) else PeriodDay(ui, date, onLog)
                }
            }
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            for (phase in CyclePhase.entries) {
                Box(Modifier.size(8.dp).clip(Shapes.pill).background(phase.color()))
                Text(phase.words(), style = label(11.sp, Palette.Faint), modifier = Modifier.padding(start = 5.dp, end = 10.dp))
            }
        }
    }
}

@Composable
private fun PeriodDay(ui: CycleUi, date: LocalDate, onLog: (LocalDate, Boolean) -> Unit) {
    val on = date in ui.logged
    val phase = ui.phase(date)
    val name = DatePattern("d MMMM", defaultLocale()).format(date)
    Box(
        Modifier
            .size(Space.touch)
            .clip(Shapes.pill)
            .toggleable(on, enabled = date <= ui.today, role = Role.Checkbox) { onLog(date, it) }
            .semantics { contentDescription = "$name${phase?.let { ", ${it.words()}" } ?: ""}" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(36.dp).clip(Shapes.pill).background(if (on) Palette.Danger else Color.Transparent), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${date.day}", style = number(14.sp, if (on) Palette.OnColor else if (date > ui.today) Palette.Faint else Palette.White))
                if (!on && phase != null) Box(Modifier.width(12.dp).height(3.dp).clip(Shapes.pill).background(phase.color()))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhaseComparison(ui: CycleUi) {
    var picked by remember { mutableStateOf(MetricKind.RECOVERY) }
    val offered = listOf(MetricKind.RECOVERY to "Recovery", MetricKind.RESTING_HEART_RATE to "RHR", MetricKind.HRV to "HRV", MetricKind.SKIN_TEMPERATURE to "Temp", MetricKind.SLEEP_DURATION to "Sleep")
    val averages = ui.averages(picked)
    Card("You, by phase") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((kind, name) in offered) Chip(name, kind == picked) { picked = kind }
        }
        Spacer(Modifier.height(8.dp))
        if (averages.size < 2) {
            Text("${picked.label()} by phase shows after a full logged cycle with the strap on.", style = body(13.sp))
        } else {
            for (phase in CyclePhase.entries) StatRow(phase.words(), averages[phase]?.let(picked::format), picked.unit().takeUnless { picked == MetricKind.SLEEP_DURATION }.orEmpty())
        }
    }
}

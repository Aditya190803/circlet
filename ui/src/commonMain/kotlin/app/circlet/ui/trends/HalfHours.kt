package app.circlet.ui.trends

import kotlinx.datetime.minus
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.TimeZone
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.time.Instant
import app.circlet.ui.design.springGentle
import app.circlet.ui.design.pressable
import app.circlet.ui.design.grouped
import app.circlet.ui.design.caps
import app.circlet.ui.design.Wheel
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.QuietButton
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.DaySpan
import app.circlet.ui.design.DaySheet
import app.circlet.core.SettingsRepository
import app.circlet.core.Outcome
import app.circlet.core.DaySummary
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.circlet.core.MetricKind
import app.circlet.core.MetricsRepository
import app.circlet.core.TimeSource
import app.circlet.ui.design.Card
import app.circlet.ui.design.ErrorState
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.HalfHourChart
import app.circlet.ui.design.IconButton
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Segmented
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.body
import app.circlet.ui.design.dateTitle
import app.circlet.ui.design.halfHourLabel
import app.circlet.ui.state.Loadable
import app.circlet.ui.state.containerViewModel
import app.circlet.ui.state.today
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * A day's own figure and its half hours. [typical] is the user's usual day, or null while it is worked out.
 * [streak] is how many days in a row reached [goal].
 */
data class HalfHours(
    val total: Double?,
    val slots: List<Double?>,
    val typical: List<Double?>? = null,
    val spans: List<DaySpan> = emptyList(),
    val goal: Int? = null,
    val streak: Int = 0,
)

data class HalfHourUiState(
    val kind: MetricKind?,
    val date: LocalDate,
    val today: LocalDate,
    val content: Loadable<HalfHours>,
)

private const val STREAK_DAYS = 60

/** One metric through one day, moving a day at a time. Never past today. */
class HalfHourViewModel(
    private val metrics: MetricsRepository,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : ViewModel() {
    private val today = time.today()
    private val shown = MutableStateFlow<Pair<MetricKind?, LocalDate>>(null to today)

    val state: StateFlow<HalfHourUiState> = shown.flatMapLatest { (kind, date) ->
        val content = if (kind == null) flowOf(Loadable.Loading) else day(kind, date).loadable(READ_FAILED)
        content.map { HalfHourUiState(kind, date, today, it) }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_AFTER_MS),
        HalfHourUiState(null, today, today, Loadable.Loading),
    )

    private fun day(kind: MetricKind, date: LocalDate): Flow<HalfHours> {
        // The usual day reads two weeks of history, so the day itself is drawn first.
        val typical = flow {
            emit(null)
            emit((metrics.typicalHalfHours(date, kind) as? Outcome.Ok)?.value)
        }
        val goal = settings.settings.map { if (kind == MetricKind.STEPS) it.stepGoal else null }.distinctUntilChanged()
            .flatMapLatest { goal ->
                if (goal == null) return@flatMapLatest flowOf(null)
                metrics.observeTrend(kind, date.minus(STREAK_DAYS, DateTimeUnit.DAY), date).map { points ->
                    goal to goalStreak(points.map { DayPoint(it.date, it.value.value) }, goal.toDouble(), today)
                }
            }
        return combine(metrics.observeDay(date), metrics.observeHalfHours(date, kind), typical, goal) { day, slots, usual, aim ->
            HalfHours(day.metricValue(kind).value, slots, usual, day.spans(time.zone()), aim?.first, aim?.second ?: 0)
        }
    }

    /** Starts on [date]. Coming back to the Day view keeps the day the user moved to. */
    fun open(kind: MetricKind, date: LocalDate) {
        if (shown.value.first != kind) show(kind, date)
    }

    fun show(kind: MetricKind, date: LocalDate) {
        shown.value = kind to minOf(date, today)
    }

    fun shift(days: Int) = shown.update { (kind, date) -> kind to minOf(date.plus(days, DateTimeUnit.DAY), today) }

    fun setGoal(steps: Int?) {
        viewModelScope.launch { settings.update(settings.settings.value.copy(stepGoal = steps)) }
    }
}

/** When the user slept and trained inside this day, for the strip under its charts. */
fun DaySummary.spans(zone: TimeZone): List<DaySpan> {
    val midnight = date.atStartOfDayIn(zone)
    fun span(start: Instant, end: Instant, color: Color, name: String): DaySpan? {
        val from = (start - midnight).inWholeMinutes.coerceIn(0, 1440).toInt()
        val until = (end - midnight).inWholeMinutes.coerceIn(0, 1440).toInt()
        return if (until > from) DaySpan(from, until, color, name) else null
    }
    return (listOfNotNull(sleep.value) + naps).mapNotNull { span(it.start, it.end, Palette.Sleep, "Sleep") } +
        activities.mapNotNull { span(it.start, it.end, Palette.Warn, "Activity") }
}

/** The Day view of a metric that moves through the day: its half hours, then what they come to. */
@Composable
internal fun HalfHourDay(kind: MetricKind, vm: HalfHourViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    var aiming by remember { mutableStateOf(false) }
    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(Glyph.ChevronLeft, "Previous day", onClick = { vm.shift(-1) })
            Text(
                dateTitle(state.date, state.today).uppercase(),
                style = caps(12.sp),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(Shapes.chip)
                    .pressable(role = Role.Button, onClickLabel = "Pick a day") { picking = true }
                    .padding(vertical = 12.dp),
            )
            val more = state.date < state.today
            IconButton(Glyph.ChevronRight, "Next day", tint = if (more) Palette.White else Palette.Ghost, enabled = more, onClick = { vm.shift(1) })
        }
        HalfHourContent(kind, state.content)
        kind.halfHourNote()?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, style = body(12.sp, Palette.Faint))
        }
    }
    if (picking) {
        DaySheet("Pick a day", state.date, state.today, onDismiss = { picking = false }) {
            vm.show(kind, it)
            picking = false
        }
    }
    val hours = (state.content as? Loadable.Ready)?.value ?: return
    if (kind == MetricKind.STEPS) StepGoalCard(hours) { aiming = true }
    if (aiming) StepGoalSheet(hours.goal, onDismiss = { aiming = false }) { vm.setGoal(it); aiming = false }
    Card(title = "Summary") {
        StatRow(if (kind in SUMMED) "Total" else "Day score", hours.total?.let { kind.format(it) }, kind.countUnit())
        val busiest = hours.busiest(kind) ?: return@Card
        StatRow(
            if (kind == MetricKind.STRESS) "Most stressed" else "Busiest half hour",
            kind.format(busiest.value),
            kind.countUnit(),
            note = halfHourLabel(busiest.index, LocalTimeFormat.current.twentyFourHour),
        )
    }
}

@Composable
private fun StepGoalCard(hours: HalfHours, onEdit: () -> Unit) {
    val goal = hours.goal
    val total = hours.total ?: 0.0
    Card("Step goal", trailing = { if (goal != null) IconButton(Glyph.Edit, "Change the step goal", Palette.Dim, onClick = onEdit) }) {
        if (goal == null) {
            Text("Set a daily goal to see how far you are and how many days in a row you reach it.", style = body(13.sp))
            Spacer(Modifier.height(12.dp))
            SecondaryButton("Set a goal", glyph = Glyph.Target, onClick = onEdit)
            return@Card
        }
        GoalBar((total / goal).toFloat())
        Spacer(Modifier.height(10.dp))
        Text(
            if (total >= goal) "Goal of ${goal.grouped()} reached." else "${(goal - total.toInt()).grouped()} to go of ${goal.grouped()}.",
            style = body(14.sp, Palette.White),
        )
        if (hours.streak > 0) {
            Text(if (hours.streak == 1) "1 day in a row" else "${hours.streak} days in a row", style = body(13.sp, Palette.Faint))
        }
    }
}

/** How much of a goal is done, as one bar that fills and turns green when it is reached. */
@Composable
fun GoalBar(fraction: Float, modifier: Modifier = Modifier) {
    val filled by animateFloatAsState(fraction.coerceIn(0f, 1f), springGentle(), label = "goal")
    Box(modifier.fillMaxWidth().height(8.dp).clip(Shapes.pill).background(Palette.Track)) {
        Box(Modifier.fillMaxWidth(filled).height(8.dp).clip(Shapes.pill).background(if (fraction >= 1f) Palette.Teal else Palette.Strain))
    }
}

private val GOALS = (2_000..30_000 step 500).toList()
private const val FIRST_GOAL = 8_000

@Composable
private fun StepGoalSheet(goal: Int?, onDismiss: () -> Unit, onSave: (Int?) -> Unit) {
    var index by remember { mutableIntStateOf(GOALS.indexOf(goal).takeIf { it >= 0 } ?: GOALS.indexOf(FIRST_GOAL)) }
    Sheet("Daily step goal", onDismiss) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Wheel(GOALS.map { it.grouped() }, index, "Steps a day", width = 160.dp, loop = false) { index = it }
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Save goal") { onSave(GOALS[index]) }
        if (goal != null) QuietButton("Remove goal") { onSave(null) }
    }
}

/** What made up the strain on [date], half hour by half hour. */
@Composable
fun ThroughTheDayCard(date: LocalDate) {
    val vm = containerViewModel { c, _ -> HalfHourViewModel(c.metrics, c.settings, c.time) }
    var picked by rememberSaveable { mutableIntStateOf(0) }
    val kind = STRAIN_KINDS[picked]
    LaunchedEffect(kind, date) { vm.show(kind, date) }
    val state by vm.state.collectAsStateWithLifecycle()
    Card("Through the day") {
        Segmented(STRAIN_KINDS.map { it.label() }, picked) { picked = it }
        Spacer(Modifier.height(12.dp))
        // The picker moves a frame before the readings do, so the old ones never wear the new unit.
        HalfHourContent(kind, if (state.kind == kind && state.date == date) state.content else Loadable.Loading)
    }
}

@Composable
private fun HalfHourContent(kind: MetricKind, content: Loadable<HalfHours>) {
    when (content) {
        Loadable.Loading -> Skeleton(Modifier.fillMaxWidth().height(160.dp))
        is Loadable.Failed -> ErrorState(content.message)
        is Loadable.Ready -> HalfHourChart(
            values = content.value.slots,
            color = { kind.barColor(it) },
            reading = kind::halfHourReading,
            emptyText = "No half-hour readings for this day",
            description = "${kind.label()} in each half hour of the day",
            max = if (kind == MetricKind.STRESS) 100.0 else null,
            scale = kind::format,
            typical = content.value.typical,
            spans = content.value.spans,
        )
    }
}

private val STRAIN_KINDS = listOf(MetricKind.STEPS, MetricKind.CALORIES, MetricKind.STRAIN)
private val SUMMED = setOf(MetricKind.STEPS, MetricKind.CALORIES)

/** The slot that did the most: the largest amount, or for strain the largest climb. Null when nothing moved. */
internal fun HalfHours.busiest(kind: MetricKind): IndexedValue<Double>? {
    val moved = if (kind == MetricKind.STRAIN) {
        slots.mapIndexed { i, value -> value?.minus(slots.getOrNull(i - 1) ?: 0.0) }
    } else {
        slots
    }
    return moved.withIndex()
        .mapNotNull { (i, value) -> value?.takeIf { it > 0 }?.let { IndexedValue(i, it) } }
        .maxByOrNull { it.value }
}

private fun MetricKind.countUnit(): String = if (this == MetricKind.STEPS) "steps" else unit()

private fun MetricKind.halfHourReading(value: Double): String =
    listOf(format(value), countUnit()).filter { it.isNotEmpty() }.joinToString(" ")

private fun MetricKind.halfHourNote(): String? = when (this) {
    MetricKind.STEPS -> "After a gap of over an hour in this phone's step readings, the steps show at the time counting picked up again."
    MetricKind.CALORIES -> "Includes the energy your body burns at rest."
    MetricKind.STRAIN -> "Each bar is the strain you had reached by then."
    else -> null
}

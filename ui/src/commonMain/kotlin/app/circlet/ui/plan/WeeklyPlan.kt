package app.circlet.ui.plan

import app.circlet.ui.state.today
import app.circlet.core.PlanGoal
import app.circlet.ui.design.label
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.circlet.core.Strain
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Icon
import app.circlet.ui.design.IconButton
import app.circlet.ui.design.MenuGroup
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.ToggleRow
import app.circlet.ui.design.body
import app.circlet.ui.design.caps
import app.circlet.ui.design.number
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.circlet.core.JournalRepository
import app.circlet.core.MetricsRepository
import app.circlet.core.PLAN_STEPS
import app.circlet.core.RecordShelf
import app.circlet.core.SettingsRepository
import app.circlet.core.Steps
import app.circlet.core.TimeSource
import app.circlet.core.UserRecords
import app.circlet.core.planProgress
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.grouped
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.state.containerViewModel
import app.circlet.ui.trends.currentWeekStart
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.daysUntil

/** One goal the user set: its [target] for the week and how much is [done]. */
data class PlanLine(val goal: PlanGoal, val target: Int, val done: Int)

data class PlanUi(val lines: List<PlanLine>, val daysLeft: Int, val stepGoal: Int?)

class PlanViewModel(metrics: MetricsRepository, journal: JournalRepository, private val records: UserRecords, settings: SettingsRepository, time: TimeSource) : ViewModel() {
    private val today = time.today()
    private val monday = currentWeekStart(today)

    val state: StateFlow<PlanUi?> = combine(
        records.observe(RecordShelf.WEEKLY_PLAN), metrics.observeRange(monday, today), journal.observeLoggedDates(), settings.settings,
    ) { stored, week, journaled, prefs ->
        val lines = PlanGoal.entries.mapNotNull { goal ->
            stored[goal.name]?.toIntOrNull()?.let { PlanLine(goal, it, planProgress(goal, week, journaled, prefs.stepGoal)) }
        }
        PlanUi(lines, 7 - monday.daysUntil(today) - 1, prefs.stepGoal)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Sets the target for [goal], or drops the goal when it is null. */
    fun set(goal: PlanGoal, target: Int?) {
        viewModelScope.launch { records.put(RecordShelf.WEEKLY_PLAN, goal.name, target?.toString()) }
    }
}

@Composable
private fun planViewModel() = containerViewModel { c, _ -> PlanViewModel(c.metrics, c.journal, c.records, c.settings, c.time) }

private fun PlanGoal.title() = when (this) {
    PlanGoal.WORKOUTS -> "Activities"
    PlanGoal.SLEEP -> "7 hours of sleep"
    PlanGoal.STEPS -> "Step goal"
    PlanGoal.EASY_ZONES -> "Zones 1 to 3"
    PlanGoal.HARD_ZONES -> "Zones 4 and 5"
    PlanGoal.JOURNAL -> "Journal"
}

private fun PlanGoal.glyph() = when (this) {
    PlanGoal.WORKOUTS -> Glyph.Run
    PlanGoal.SLEEP -> Glyph.Moon
    PlanGoal.STEPS -> Glyph.Steps
    PlanGoal.EASY_ZONES -> Glyph.Heart
    PlanGoal.HARD_ZONES -> Glyph.Bolt
    PlanGoal.JOURNAL -> Glyph.Journal
}

private fun PlanGoal.amount(count: Int): String = when (this) {
    PlanGoal.EASY_ZONES, PlanGoal.HARD_ZONES -> hoursMinutes(count)
    else -> "$count"
}

private fun PlanGoal.per(stepGoal: Int?): String = when (this) {
    PlanGoal.WORKOUTS -> "Started or detected, in a week"
    PlanGoal.SLEEP -> "Nights a week"
    PlanGoal.STEPS -> "Days a week with ${(stepGoal ?: PLAN_STEPS).grouped()} steps"
    PlanGoal.EASY_ZONES -> "Easy and steady effort, in a week"
    PlanGoal.HARD_ZONES -> "Hard effort, in a week"
    PlanGoal.JOURNAL -> "Days a week with an entry"
}

private fun daysLeftWords(days: Int) = when (days) {
    0 -> "Last day of the week"
    1 -> "1 day left"
    else -> "$days days left"
}

@Composable
private fun PlanProgress(line: PlanLine) {
    val met = line.done >= line.target
    Column(Modifier.padding(vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(line.goal.glyph(), if (met) Palette.Teal else Palette.Dim, 18.dp)
            Spacer(Modifier.width(10.dp))
            Text(line.goal.title().uppercase(), style = caps(10.5.sp), modifier = Modifier.weight(1f))
            Text("${line.goal.amount(line.done)} of ${line.goal.amount(line.target)}", style = number(14.sp, if (met) Palette.Teal else Palette.White))
        }
        Spacer(Modifier.height(7.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(Shapes.pill).background(Palette.Track)) {
            val share = (line.done.toFloat() / line.target).coerceIn(0f, 1f)
            if (share > 0f) Box(Modifier.fillMaxWidth(share).height(6.dp).clip(Shapes.pill).background(if (met) Palette.Teal else Palette.Strain))
        }
    }
}

/** This week's goals on Home, or an offer to set some. */
@Composable
fun PlanCard(onOpen: () -> Unit) {
    val ui = planViewModel().state.collectAsStateWithLifecycle().value ?: return
    Card("My plan", trailing = { Icon(Glyph.ChevronRight, Palette.White, 13.dp) }, onClick = onOpen) {
        if (ui.lines.isEmpty()) {
            Text("Pick a few goals for the week, such as three workouts or five good nights.", style = body(13.sp))
        } else {
            ui.lines.forEach { PlanProgress(it) }
            Text(
                "${ui.lines.count { it.done >= it.target }} of ${ui.lines.size} met · ${daysLeftWords(ui.daysLeft)}",
                style = label(12.sp, Palette.Faint), modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
fun PlanScreen(onBack: () -> Unit) {
    val vm = planViewModel()
    val ui = vm.state.collectAsStateWithLifecycle().value
    Column(Modifier.fillMaxSize()) {
        DetailHeader("My plan", onBack = onBack)
        ScreenColumn {
            if (ui == null) return@ScreenColumn
            if (ui.lines.isNotEmpty()) {
                Card("This week", trailing = { Text(daysLeftWords(ui.daysLeft), style = label(12.sp, Palette.Dim)) }) { ui.lines.forEach { PlanProgress(it) } }
            }
            MenuGroup("Goals") {
                PlanGoal.entries.forEachIndexed { index, goal ->
                    if (index > 0) Divider()
                    val target = ui.lines.firstOrNull { it.goal == goal }?.target
                    ToggleRow(goal.title(), target != null, goal.per(ui.stepGoal), goal.glyph()) { on -> vm.set(goal, if (on) goal.suggested else null) }
                    if (target != null) TargetStepper(goal, target) { vm.set(goal, it) }
                }
            }
            Text("Every week starts again on Monday.", style = body(13.sp, Palette.Faint), modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

@Composable
private fun TargetStepper(goal: PlanGoal, target: Int, onChange: (Int) -> Unit) {
    val at = goal.choices.indexOfFirst { it >= target }.coerceAtLeast(0)
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        IconButton(Glyph.Minus, "Lower the ${goal.title()} goal", enabled = at > 0) { onChange(goal.choices[at - 1]) }
        Text(goal.amount(target), style = number(24.sp), textAlign = TextAlign.Center, modifier = Modifier.width(96.dp))
        IconButton(Glyph.Plus, "Raise the ${goal.title()} goal", enabled = at < goal.choices.lastIndex) { onChange(goal.choices[at + 1]) }
    }
}

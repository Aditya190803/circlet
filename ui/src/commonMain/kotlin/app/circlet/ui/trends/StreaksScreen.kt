package app.circlet.ui.trends

import app.circlet.ui.state.today
import app.circlet.ui.design.label
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import app.circlet.core.Steps
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.caps
import app.circlet.ui.design.number
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.circlet.core.JournalRepository
import app.circlet.core.MetricKind
import app.circlet.core.MetricsRepository
import app.circlet.core.Milestone
import app.circlet.core.SettingsRepository
import app.circlet.core.TimeSource
import app.circlet.core.TrendPoint
import app.circlet.core.dayStreak
import app.circlet.core.longestStreak
import app.circlet.core.milestone
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.grouped
import app.circlet.ui.state.containerViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

private const val GOOD_SLEEP = 70.0

/** Days in a row, now and at best. */
data class Streak(val now: Int, val best: Int)

data class StreaksUi(val sleep: Streak, val steps: Streak?, val journal: Streak, val nights: Milestone, val activities: Milestone, val journalDays: Milestone)

class StreaksViewModel(metrics: MetricsRepository, journal: JournalRepository, settings: SettingsRepository, time: TimeSource) : ViewModel() {
    private val today = time.today()
    private val from = today.minus(2, DateTimeUnit.YEAR)

    val state: StateFlow<StreaksUi?> = combine(
        metrics.observeTrend(MetricKind.SLEEP_PERFORMANCE, from, today), metrics.observeTrend(MetricKind.STEPS, from, today),
        metrics.observeActivities(), journal.observeLoggedDates(), settings.settings,
    ) { sleep, steps, activities, logged, prefs ->
        fun streak(dates: Set<LocalDate>) = Streak(dayStreak(dates, today), longestStreak(dates))
        fun reaching(points: List<TrendPoint>, least: Double) = points.filter { (it.value.value ?: -1.0) >= least }.map { it.date }.toSet()
        StreaksUi(
            sleep = streak(reaching(sleep, GOOD_SLEEP)),
            steps = prefs.stepGoal?.let { streak(reaching(steps, it.toDouble())) },
            journal = streak(logged),
            nights = milestone(sleep.count { it.value.present }),
            activities = milestone(activities.size),
            journalDays = milestone(logged.size),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), null)
}

/** Days in a row, and the totals worth noticing. */
@Composable
fun StreaksScreen(onBack: () -> Unit) {
    val vm = containerViewModel { c, _ -> StreaksViewModel(c.metrics, c.journal, c.settings, c.time) }
    val ui = vm.state.collectAsStateWithLifecycle().value
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Streaks and milestones", onBack = onBack)
        ScreenColumn {
            if (ui == null) {
                Skeleton(Modifier.fillMaxWidth().height(240.dp))
                return@ScreenColumn
            }
            Card("Days in a row") {
                StreakRow("Sleep performance of 70% or more", ui.sleep)
                Divider()
                if (ui.steps != null) StreakRow("Step goal", ui.steps) else StatRow("Step goal", "Not set", note = "Set one on the Steps page")
                Divider()
                StreakRow("Journal", ui.journal)
            }
            Card("Milestones") {
                MilestoneRow("Nights recorded", ui.nights)
                Divider()
                MilestoneRow("Activities", ui.activities)
                Divider()
                MilestoneRow("Journal days", ui.journalDays)
            }
        }
    }
}

@Composable
private fun StreakRow(name: String, streak: Streak) = StatRow(name, "${streak.now}", if (streak.now == 1) "day" else "days", note = "Best ${streak.best}")

@Composable
private fun MilestoneRow(name: String, milestone: Milestone) {
    Column(Modifier.padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name.uppercase(), style = caps(11.sp), modifier = Modifier.weight(1f))
            Text(milestone.total.grouped(), style = number(18.sp))
        }
        val next = milestone.next ?: return
        val floor = milestone.reached ?: 0
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(Shapes.pill).background(Palette.Track)) {
            val share = (milestone.total - floor).toFloat() / (next - floor)
            if (share > 0f) Box(Modifier.fillMaxWidth(share).height(6.dp).clip(Shapes.pill).background(Palette.Teal))
        }
        Text(
            "${(next - milestone.total).grouped()} more to ${next.grouped()}" + (milestone.reached?.let { " · passed ${it.grouped()}" } ?: ""),
            style = label(11.sp, Palette.Faint), modifier = Modifier.padding(top = 6.dp),
        )
    }
}

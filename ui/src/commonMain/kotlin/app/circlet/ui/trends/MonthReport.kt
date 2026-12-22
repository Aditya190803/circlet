package app.circlet.ui.trends

import app.circlet.core.MetricKind
import app.circlet.ui.state.today
import app.circlet.ui.design.label
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.DatePattern
import app.circlet.ui.design.Divider
import app.circlet.ui.design.EmptyState
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.IconButton
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.barDay
import app.circlet.ui.design.defaultLocale
import app.circlet.ui.design.glyph
import app.circlet.ui.design.title
import app.circlet.ui.state.containerViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.circlet.core.JournalRepository
import app.circlet.core.MetricsRepository
import app.circlet.core.Sport
import app.circlet.core.TimeSource
import app.circlet.ui.design.Palette
import app.circlet.ui.design.format
import app.circlet.ui.journal.unit
import kotlin.math.roundToInt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.yearMonth
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

private val REPORTED = listOf(
    MetricKind.RECOVERY, MetricKind.SLEEP_PERFORMANCE, MetricKind.SLEEP_DURATION, MetricKind.HRV, MetricKind.RESTING_HEART_RATE,
    MetricKind.STRAIN, MetricKind.STRESS, MetricKind.STEPS, MetricKind.CALORIES,
)

/** One measure over a month: its average, and the average of the month before where that has one. */
data class MonthLine(val kind: MetricKind, val average: Double?, val before: Double?)

data class MonthReport(
    val lines: List<MonthLine>,
    val recordedDays: Int,
    val bestRecovery: DayPoint?,
    val sports: List<Pair<Sport, Int>>,
    val journalDays: Int,
)

data class MonthReportUi(val month: YearMonth, val canShowNext: Boolean, val report: MonthReport?)

internal fun monthAverages(points: List<DayPoint>, month: YearMonth): Pair<Double?, Double?> {
    val before = month.minus(1, DateTimeUnit.MONTH)
    fun mean(of: YearMonth) = points.filter { it.date.yearMonth == of }.mapNotNull { it.value }.takeIf { it.isNotEmpty() }?.average()
    return mean(month) to mean(before)
}

@OptIn(ExperimentalCoroutinesApi::class)
class MonthReportViewModel(private val metrics: MetricsRepository, private val journal: JournalRepository, private val time: TimeSource) : ViewModel() {
    private val today = time.today()
    private val shown = MutableStateFlow(today.yearMonth)

    val state: StateFlow<MonthReportUi> = shown.flatMapLatest { month ->
        report(month).map { MonthReportUi(month, month < today.yearMonth, it) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), MonthReportUi(today.yearMonth, false, null))

    fun shift(months: Int) = shown.update { minOf(it.plus(months, DateTimeUnit.MONTH), today.yearMonth) }

    private fun report(month: YearMonth): Flow<MonthReport> {
        val from = month.minus(1, DateTimeUnit.MONTH).firstDay
        val to = minOf(month.lastDay, today)
        val series = combine(REPORTED.map { kind -> metrics.observeTrend(kind, from, to).map { points -> kind to points.map { DayPoint(it.date, it.value.value) } } }) { it.toList() }
        return combine(series, metrics.observeActivities(), journal.observeLoggedDates()) { all, activities, logged ->
            fun inMonth(date: LocalDate) = date.yearMonth == month
            val zone = time.zone()
            MonthReport(
                lines = all.map { (kind, points) -> monthAverages(points, month).let { MonthLine(kind, it.first, it.second) } },
                recordedDays = all.flatMap { (_, points) -> points.filter { it.value != null && inMonth(it.date) }.map { it.date } }.toSet().size,
                bestRecovery = all.first { it.first == MetricKind.RECOVERY }.second.filter { it.value != null && inMonth(it.date) }.maxByOrNull { it.value!! },
                sports = activities.filter { inMonth(it.start.toLocalDateTime(zone).date) }.groupingBy { it.sport }.eachCount().toList().sortedByDescending { it.second },
                journalDays = logged.count(::inMonth),
            )
        }
    }
}

private fun MetricKind.withItsUnit(value: Double): String = when {
    isDuration() || unit().isEmpty() -> format(value)
    unit() == "%" -> format(value) + "%"
    else -> "${format(value)} ${unit()}"
}

/** A month in averages against the month before it. */
@Composable
fun MonthReportScreen(onBack: () -> Unit) {
    val vm = containerViewModel { c, _ -> MonthReportViewModel(c.metrics, c.journal, c.time) }
    val ui by vm.state.collectAsStateWithLifecycle()
    val name = DatePattern("MMMM yyyy", defaultLocale()).format(ui.month.firstDay)
    val previous = DatePattern("MMMM", defaultLocale()).format(ui.month.minus(1, DateTimeUnit.MONTH).firstDay)
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Monthly report", onBack = onBack)
        ScreenColumn {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(Glyph.ChevronLeft, "Previous month") { vm.shift(-1) }
                Text(name, style = title(17.sp), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                IconButton(Glyph.ChevronRight, "Next month", enabled = ui.canShowNext) { vm.shift(1) }
            }
            val report = ui.report
            when {
                report == null -> Skeleton(Modifier.fillMaxWidth().height(300.dp))
                report.recordedDays == 0 -> Card { EmptyState(Glyph.Calendar, "Nothing recorded", "This month has no days from your strap.") }
                else -> {
                    Card("Averages") {
                        report.lines.filter { it.average != null }.forEachIndexed { index, line ->
                            if (index > 0) Divider()
                            StatRow(
                                line.kind.label(), line.kind.withItsUnit(line.average!!),
                                note = line.before?.let { "${line.kind.withItsUnit(it)} in $previous" },
                            )
                        }
                    }
                    Card("The month") {
                        StatRow("Days recorded", "${report.recordedDays}")
                        report.bestRecovery?.let { best ->
                            Divider()
                            StatRow("Best recovery", "${best.value!!.roundToInt()}%", note = best.date.barDay())
                        }
                        Divider()
                        StatRow("Journal days", "${report.journalDays}")
                    }
                    if (report.sports.isNotEmpty()) {
                        Card("Activities") {
                            report.sports.forEachIndexed { index, (sport, count) ->
                                if (index > 0) Divider()
                                ListRow(sport.label(), sport.glyph(), value = "$count", valueColor = Palette.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

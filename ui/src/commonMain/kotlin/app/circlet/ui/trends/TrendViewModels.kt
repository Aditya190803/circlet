package app.circlet.ui.trends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.circlet.core.DaySummary
import app.circlet.core.SLEEP_DEBT_WINDOW_DAYS
import app.circlet.core.sleepDebtForRange
import app.circlet.core.MetricKind
import app.circlet.core.MetricsRepository
import app.circlet.core.Outcome
import app.circlet.core.TimeSource
import app.circlet.core.TrendRange
import app.circlet.core.WeeklyRecap
import app.circlet.ui.design.words
import app.circlet.ui.state.Loadable
import app.circlet.ui.state.today
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minus
import kotlinx.datetime.yearMonth

internal const val READ_FAILED = "Circlet could not read your history from its storage."
internal const val STOP_AFTER_MS = 5_000L

internal fun <T> Flow<T>.loadable(failure: String): Flow<Loadable<T>> =
    map<T, Loadable<T>> { Loadable.Ready(it) }
        .onStart { emit(Loadable.Loading) }
        .catch { emit(Loadable.Failed(failure)) }

/** One metric's row on the overview: the latest real reading and its average over the last 30 days. */
data class KindRow(
    val kind: MetricKind,
    val latest: Double?,
    val average: Double?,
    val points: List<Float?>,
)

data class TrendsUiState(
    val today: LocalDate,
    val month: YearMonth,
    val canShowNext: Boolean,
    /** The metric the calendar rings show: one of [CALENDAR_KINDS]. */
    val calendarKind: MetricKind,
    /** [calendarKind] by date for the displayed month. Days without a stored row are absent from the map. */
    val calendar: Loadable<Map<LocalDate, Double?>>,
    val rows: Loadable<List<KindRow>>,
) {
    companion object {
        fun initial(today: LocalDate) = TrendsUiState(
            today = today,
            month = today.yearMonth,
            canShowNext = false,
            calendarKind = CALENDAR_KINDS.first(),
            calendar = Loadable.Loading,
            rows = Loadable.Loading,
        )
    }
}

/** The month calendar and the per-metric overview. */
class TrendsViewModel(private val metrics: MetricsRepository, time: TimeSource) : ViewModel() {
    private val today: LocalDate = time.today()
    private val month = MutableStateFlow(today.yearMonth)
    private val calendarKind = MutableStateFlow(CALENDAR_KINDS.first())

    private val calendar: Flow<Loadable<Map<LocalDate, Double?>>> =
        combine(month, calendarKind) { shown, kind -> shown to kind }.flatMapLatest { (shown, kind) ->
            metrics.observeRange(shown.firstDay, minOf(shown.lastDay, today))
                .map { days -> days.associate { it.date to it.metricValue(kind).value } }
                .loadable(READ_FAILED)
        }

    private val overviewFrom = currentWindow(TrendRange.MONTH, today).from
    private val overview: Flow<Loadable<List<KindRow>>> = metrics
        .observeRange(overviewFrom.minus(SLEEP_DEBT_WINDOW_DAYS - 1L, DateTimeUnit.DAY), today)
        .map { days -> overviewRows(days) }
        .loadable(READ_FAILED)

    val state: StateFlow<TrendsUiState> = combine(month, calendarKind, calendar, overview) { shown, kind, cal, rows ->
        TrendsUiState(
            today = today,
            month = shown,
            canShowNext = canShowMonthAfter(shown, today),
            calendarKind = kind,
            calendar = cal,
            rows = rows,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), TrendsUiState.initial(today))

    /** Moves the calendar by [months]. Never past the month containing today. */
    fun shiftMonth(months: Long) {
        month.update { shiftMonth(it, months, today) }
    }

    /** Colours the calendar by [kind], which must be one of [CALENDAR_KINDS]. */
    fun showOnCalendar(kind: MetricKind) {
        if (kind in CALENDAR_KINDS) calendarKind.value = kind
    }

    private fun overviewRows(days: List<DaySummary>): List<KindRow> {
        val ordered = days.filter { it.date >= overviewFrom }.sortedBy { it.date }
        return MetricKind.values().map { kind ->
            val values = ordered.map { trendReading(kind, it, days) }
            KindRow(
                kind = kind,
                latest = values.lastOrNull { it != null },
                average = values.averageOrNull(),
                points = values.map { it?.toFloat() },
            )
        }
    }
}

data class MetricTrendUiState(
    val range: TrendRange,
    val content: Loadable<MetricTrend>,
    /** Whether a later period exists to move to. */
    val canShowNext: Boolean = false,
)

/** One metric over a stretch of days, with its equal previous period for comparison. */
class MetricTrendViewModel(private val metrics: MetricsRepository, time: TimeSource) : ViewModel() {
    private data class Shown(val kind: MetricKind?, val range: TrendRange, val back: Int)

    private val today: LocalDate = time.today()
    private val shown = MutableStateFlow(Shown(null, TrendRange.WEEK, 0))

    val state: StateFlow<MetricTrendUiState> = shown
        .flatMapLatest { (kind, range, back) ->
            if (kind == null) {
                flowOf(MetricTrendUiState(range, Loadable.Loading))
            } else {
                trend(kind, range, back).map { MetricTrendUiState(range, it, canShowNext = back > 0) }
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_AFTER_MS),
            MetricTrendUiState(TrendRange.WEEK, Loadable.Loading),
        )

    /** Sets the metric the screen shows. The screen calls this when it opens and when the kind changes. */
    fun open(metric: MetricKind) = shown.update { it.copy(kind = metric) }

    fun select(newRange: TrendRange) = shown.update { it.copy(range = newRange, back = 0) }

    /** Moves by whole periods. Never past the one that ends today. */
    fun shift(periods: Int) = shown.update { it.copy(back = (it.back - periods).coerceAtLeast(0)) }

    private fun trend(metric: MetricKind, selected: TrendRange, back: Int): Flow<Loadable<MetricTrend>> {
        val end = today.minus(back * selected.days, DateTimeUnit.DAY)
        return metrics.observeTrend(metric, previousWindow(selected, end).from, end)
            .map { points ->
                val byDate = points.associate { it.date to it.value.value }
                metricTrend(metric, selected, end) { byDate[it] }
            }
            .loadable(READ_FAILED)
    }
}

data class WeeklyRecapUiState(
    val weekStart: LocalDate,
    val canShowNext: Boolean,
    val content: Loadable<WeeklyRecap>,
)

/** One week at a time, from the current week back. */
class WeeklyRecapViewModel(private val metrics: MetricsRepository, time: TimeSource) : ViewModel() {
    private val today: LocalDate = time.today()
    private val week = MutableStateFlow(currentWeekStart(today))
    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = messageChannel.receiveAsFlow()

    val state: StateFlow<WeeklyRecapUiState> = week.flatMapLatest { shown ->
        flow {
            val canNext = canShowWeekAfter(shown, today)
            emit(WeeklyRecapUiState(shown, canNext, Loadable.Loading))
            emit(WeeklyRecapUiState(shown, canNext, load(shown)))
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_AFTER_MS),
        WeeklyRecapUiState(currentWeekStart(today), canShowWeekAfter(currentWeekStart(today), today), Loadable.Loading),
    )

    /** Moves by [weeks]. Never past the current week. */
    fun shiftWeek(weeks: Long) {
        week.update { shiftWeek(it, weeks, today) }
    }

    private suspend fun load(weekStart: LocalDate): Loadable<WeeklyRecap> =
        when (val result = metrics.weeklyRecap(weekStart)) {
            is Outcome.Ok -> Loadable.Ready(result.value)
            is Outcome.Err -> {
                val words = result.error.words()
                messageChannel.send(words)
                Loadable.Failed(words)
            }
        }
}

data class RecordsUiState(val content: Loadable<List<RecordGroup>>)

/** Personal records, grouped by kind. */
class RecordsViewModel(private val metrics: MetricsRepository) : ViewModel() {
    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = messageChannel.receiveAsFlow()

    val state: StateFlow<RecordsUiState> = flow {
        emit(RecordsUiState(Loadable.Loading))
        emit(RecordsUiState(load()))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), RecordsUiState(Loadable.Loading))

    private suspend fun load(): Loadable<List<RecordGroup>> =
        when (val result = metrics.records()) {
            is Outcome.Ok -> Loadable.Ready(groupRecords(result.value))
            is Outcome.Err -> {
                val words = result.error.words()
                messageChannel.send(words)
                Loadable.Failed(words)
            }
        }
}


private fun trendReading(metric: MetricKind, day: DaySummary, days: List<DaySummary>): Double? =
    if (metric == MetricKind.SLEEP_DEBT) {
        sleepDebtForRange(days, day.date.minus(SLEEP_DEBT_WINDOW_DAYS - 1L, DateTimeUnit.DAY), day.date)
            .shortfall.value?.let { it.inWholeSeconds / 60.0 }
    } else day.metricValue(metric).value

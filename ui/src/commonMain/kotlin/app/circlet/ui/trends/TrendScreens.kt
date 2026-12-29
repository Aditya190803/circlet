package app.circlet.ui.trends

import app.circlet.core.Recovery
import app.circlet.core.Strain
import app.circlet.ui.design.format
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.circlet.core.DaySummary
import app.circlet.core.HALF_HOUR_KINDS
import app.circlet.core.MetricKind
import app.circlet.core.MetricsRepository
import app.circlet.core.RecordKind
import app.circlet.core.TrendRange
import app.circlet.core.WeeklyRecap
import app.circlet.ui.LocalMessenger
import app.circlet.ui.day.commonReasons
import app.circlet.ui.design.RangeBar
import app.circlet.ui.design.RangeLegend
import app.circlet.ui.design.RangeTag
import app.circlet.ui.design.rangeStatus
import app.circlet.ui.design.forKind
import app.circlet.ui.state.today
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.EmptyState
import app.circlet.ui.design.ErrorState
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.IconButton
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.MonthCell
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Segmented
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.Space
import app.circlet.ui.design.Sparkline
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.WeekBars
import app.circlet.ui.design.body
import app.circlet.ui.design.decimal
import app.circlet.ui.design.dateTitle
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.label
import app.circlet.ui.design.narrowDay
import app.circlet.ui.design.number
import app.circlet.ui.state.Loadable
import app.circlet.ui.state.containerViewModel
import app.circlet.ui.design.DatePattern
import app.circlet.ui.design.DayNameStyle
import app.circlet.ui.design.configurationLocale
import app.circlet.ui.design.defaultLocale
import app.circlet.ui.design.displayName
import app.circlet.ui.design.pressable
import kotlin.math.roundToInt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plus

/** The month calendar, the reports that sum it up, the per-metric overview, then streaks and records. */
@Composable
fun TrendsScreen(
    onBack: (() -> Unit)?,
    onOpenMetric: (MetricKind) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenRecap: () -> Unit,
    onOpenRecords: () -> Unit,
    onOpenMonth: () -> Unit = {},
    onOpenStreaks: () -> Unit = {},
) {
    val vm = containerViewModel { c, _ -> TrendsViewModel(c.metrics, c.time) }
    val state by vm.state.collectAsStateWithLifecycle()
    ScreenColumn {
        DetailHeader("Trends", onBack = onBack)
        when (val calendar = state.calendar) {
            Loadable.Loading -> Card(title = monthTitle(state.month)) {
                CalendarKindPicker(state.calendarKind, vm::showOnCalendar)
                Skeleton(Modifier.fillMaxWidth().height(240.dp))
            }
            is Loadable.Failed -> ErrorState(calendar.message)
            is Loadable.Ready -> Card(
                title = monthTitle(state.month),
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(Glyph.ChevronLeft, "Previous month", onClick = { vm.shiftMonth(-1) })
                        IconButton(
                            Glyph.ChevronRight,
                            "Next month",
                            enabled = state.canShowNext,
                            onClick = { vm.shiftMonth(1) },
                        )
                    }
                },
            ) {
                CalendarKindPicker(state.calendarKind, vm::showOnCalendar)
                WeekdayHeader()
                CalendarGrid(state.month, state.today, state.calendarKind, calendar.value, onOpenDay)
                MonthSummary(state.calendarKind, calendar.value)
            }
        }
        Card(title = "Reports") {
            ListRow(
                title = "Weekly recap",
                glyph = Glyph.Document,
                subtitle = "Averages and days for one week",
                onClick = onOpenRecap,
            )
            ListRow(
                title = "Monthly report",
                glyph = Glyph.Calendar,
                subtitle = "A month against the one before",
                onClick = onOpenMonth,
            )
        }
        when (val rows = state.rows) {
            Loadable.Loading -> Card(title = "Last 30 days") {
                Skeleton(Modifier.fillMaxWidth().height(160.dp))
            }
            is Loadable.Failed -> ErrorState(rows.message)
            is Loadable.Ready -> Card(title = "Last 30 days") {
                KindList(rows.value, onOpenMetric)
            }
        }
        Card(title = "Streaks and records") {
            ListRow(
                title = "Streaks and milestones",
                glyph = Glyph.Star,
                subtitle = "Days in a row, and totals",
                onClick = onOpenStreaks,
            )
            ListRow(
                title = "Personal records",
                glyph = Glyph.Trophy,
                subtitle = "Your best day for each measure",
                onClick = onOpenRecords,
            )
        }
    }
}

private val RANGE_NAMES = listOf("Week", "Month", "3M", "6M", "1Y")

/** One metric through a day where it moves within one, opening on [date], or over a longer stretch: chart, usual range, summary, and the day list. */
@Composable
fun MetricTrendScreen(kind: MetricKind, date: LocalDate, onBack: () -> Unit) {
    val vm = containerViewModel { c, _ -> MetricTrendViewModel(c.metrics, c.time) }
    LaunchedEffect(kind) { vm.open(kind) }
    val state by vm.state.collectAsStateWithLifecycle()
    val rangeVm = containerViewModel { c, _ -> RangeDayViewModel(c.metrics, date, c.time.today()) }
    val rangeDay by rangeVm.day.collectAsStateWithLifecycle()
    val hasDay = kind in HALF_HOUR_KINDS
    val dayVm = containerViewModel { c, _ -> HalfHourViewModel(c.metrics, c.settings, c.time) }
    LaunchedEffect(dayVm) { if (hasDay) dayVm.open(kind, date) }
    var showDay by rememberSaveable(kind) { mutableStateOf(hasDay) }
    val openDay: ((LocalDate) -> Unit)? = if (hasDay) ({ dayVm.show(kind, it); showDay = true }) else null
    Column(Modifier.fillMaxSize()) {
        DetailHeader(kind.label(), onBack = onBack)
        ScreenColumn {
            val options = if (hasDay) listOf("Day") + RANGE_NAMES else RANGE_NAMES
            Segmented(
                options = options,
                selected = if (showDay) 0 else state.range.ordinal + options.size - RANGE_NAMES.size,
                onSelect = { index ->
                    showDay = options[index] == "Day"
                    if (!showDay) vm.select(TrendRange.entries[index - (options.size - RANGE_NAMES.size)])
                },
            )
            if (showDay) {
                HalfHourDay(kind, dayVm)
            } else {
                val yourRange: @Composable () -> Unit = { rangeDay?.let { YourRangeCard(kind, it, rangeVm.today) } }
                when (val content = state.content) {
                    Loadable.Loading -> Skeleton(Modifier.fillMaxWidth().height(220.dp))
                    is Loadable.Failed -> ErrorState(content.message)
                    is Loadable.Ready -> TrendBody(kind, content.value, state.canShowNext, vm::shift, openDay, yourRange)
                }
            }
        }
    }
}

/** The summary of [date], the day the screen was opened from, for the range card. Null until it arrives or when it cannot be read. */
private class RangeDayViewModel(metrics: MetricsRepository, date: LocalDate, val today: LocalDate) : ViewModel() {
    val day: StateFlow<DaySummary?> = metrics.observeDay(date)
        .map<DaySummary, DaySummary?> { it }
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Kinds judged against the user's usual band. For the others a day outside it is ordinary, so only the bar is drawn. */
private val JUDGED_KINDS = setOf(MetricKind.HRV, MetricKind.RESTING_HEART_RATE, MetricKind.RESPIRATORY_RATE, MetricKind.SKIN_TEMPERATURE)

/** Where [day]'s value sits against the user's own usual band and the ideal one. Absent when the day has no reference for [kind]. */
@Composable
private fun YourRangeCard(kind: MetricKind, day: DaySummary, today: LocalDate) {
    val ref = day.references.forKind(kind) ?: return
    val value = day.metricValue(kind).value
    val status = if (kind in JUDGED_KINDS) rangeStatus(value, ref.personal, kind.digits()) else null
    Card(title = "Your range") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(value?.let { kind.withUnit(it) } ?: "No reading", style = number(24.sp, if (value == null) Palette.Faint else Palette.White))
                Text(dateTitle(day.date, today), style = label(11.sp, Palette.Faint))
            }
            if (status != null) RangeTag(status)
        }
        Spacer(Modifier.height(10.dp))
        RangeBar(value, ref.personal, ref.ideal)
        RangeLegend(
            personal = ref.personal,
            personalDays = ref.personalDays,
            ideal = ref.ideal,
            format = { kind.format(it) },
        )
        commonReasons(kind, status)?.let {
            Text(it, style = body(13.sp, Palette.White), modifier = Modifier.padding(bottom = 8.dp))
        }
        Text(
            "Typical is what your own last four weeks look like." + (ref.idealLabel?.let { " Ideal is a general guide, not a verdict on this day: ${it.replaceFirstChar(Char::lowercase)}." } ?: ""),
            style = body(12.sp, Palette.Faint),
        )
    }
}

/** One week at a time, from the current week back. Every field of the recap is shown. */
@Composable
fun WeeklyRecapScreen(onBack: () -> Unit) {
    val vm = containerViewModel { c, _ -> WeeklyRecapViewModel(c.metrics, c.time) }
    val messenger = LocalMessenger.current
    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }
    val state by vm.state.collectAsStateWithLifecycle()
    ScreenColumn {
        DetailHeader("Weekly recap", onBack = onBack)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(Glyph.ChevronLeft, "Previous week", onClick = { vm.shiftWeek(-1) })
            Text(
                weekLabel(state.weekStart),
                style = label(14.sp, Palette.White),
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            IconButton(
                Glyph.ChevronRight,
                "Next week",
                enabled = state.canShowNext,
                onClick = { vm.shiftWeek(1) },
            )
        }
        when (val content = state.content) {
            Loadable.Loading -> Skeleton(Modifier.fillMaxWidth().height(260.dp))
            is Loadable.Failed -> ErrorState(content.message)
            is Loadable.Ready -> RecapBody(content.value)
        }
    }
}

/** Personal records grouped by kind, each with its value, unit and date. */
@Composable
fun RecordsScreen(onBack: () -> Unit) {
    val vm = containerViewModel { c, _ -> RecordsViewModel(c.metrics) }
    val messenger = LocalMessenger.current
    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }
    val state by vm.state.collectAsStateWithLifecycle()
    ScreenColumn {
        DetailHeader("Personal records", onBack = onBack)
        when (val content = state.content) {
            Loadable.Loading -> Skeleton(Modifier.fillMaxWidth().height(200.dp))
            is Loadable.Failed -> ErrorState(content.message)
            is Loadable.Ready -> {
                if (content.value.isEmpty()) {
                    EmptyState(
                        glyph = Glyph.Target,
                        heading = "No records yet",
                        text = "Records appear as data builds up. Your best strain, longest sleep and " +
                            "highest heart rate will be listed here once there is enough history.",
                    )
                } else {
                    content.value.forEach { group -> RecordCard(group) }
                }
            }
        }
    }
}

@Composable
private fun KindList(rows: List<KindRow>, onOpenMetric: (MetricKind) -> Unit) {
    if (rows.all { it.latest == null }) {
        EmptyState(
            glyph = Glyph.Trends,
            heading = "No readings yet",
            text = "Trends fill in once the strap has recorded a few days.",
        )
        return
    }
    rows.forEach { row -> MetricStatRow(row, onClick = { onOpenMetric(row.kind) }) }
}

/** A [StatRow] with a sparkline between the name and the value. Names, notes and values follow the stat-row layout. */
@Composable
private fun MetricStatRow(row: KindRow, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .pressable(pressedScale = 0.985f, role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(row.kind.label(), style = label())
            val note = row.average?.let { "30-day avg ${row.kind.withUnit(it)}" } ?: "No readings in the last 30 days"
            Text(note, style = label(10.sp, Palette.Faint), modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(12.dp))
        Sparkline(
            values = row.points,
            color = row.kind.sparkColor(),
            modifier = Modifier.width(64.dp).height(28.dp),
        )
        Spacer(Modifier.width(12.dp))
        val latest = row.latest
        if (latest == null) {
            Text("No reading", style = label(11.sp, Palette.Faint))
        } else {
            Text(row.kind.format(latest) + if (row.kind.unit() == "%") "%" else "", style = number(22.sp, Palette.White))
            val unit = row.kind.unit()
            if (unit.isNotEmpty() && unit != "%" && !row.kind.isDuration()) {
                Text(" $unit", style = label(11.sp, Palette.Faint))
            }
        }
        Icon(Glyph.ChevronRight, Palette.Faint, 18.dp, Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun WeekdayHeader() {
    Row(Modifier.fillMaxWidth()) {
        DayOfWeek.entries.forEach { day ->
            Text(
                day.displayName(DayNameStyle.NARROW, configurationLocale()),
                style = label(11.sp, Palette.Faint),
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CalendarKindPicker(selected: MetricKind, onSelect: (MetricKind) -> Unit) {
    Segmented(
        options = CALENDAR_KINDS.map { it.calendarName() },
        selected = CALENDAR_KINDS.indexOf(selected).coerceAtLeast(0),
        onSelect = { onSelect(CALENDAR_KINDS[it]) },
    )
    Spacer(Modifier.height(12.dp))
}

private fun MetricKind.calendarName(): String = when (this) {
    MetricKind.SLEEP_PERFORMANCE -> "Sleep"
    else -> label()
}

private fun MetricKind.calendarColor(value: Double?): Color = when (this) {
    MetricKind.RECOVERY -> Palette.recovery(value?.roundToInt())
    MetricKind.STRAIN -> Palette.Strain
    else -> Palette.Sleep
}

/** The month in one or two lines, and what the plain and faded day numbers mean. */
@Composable
private fun MonthSummary(kind: MetricKind, values: Map<LocalDate, Double?>) {
    val tally = monthTally(values)
    Spacer(Modifier.height(12.dp))
    if (tally.average == null) {
        Text("No ${kind.calendarName().lowercase()} scores this month yet.", style = body(14.sp))
    } else {
        val unit = if (kind == MetricKind.STRAIN) "" else "%"
        val days = if (tally.scored == 1) "1 day" else "${tally.scored} days"
        Text("$days scored · average ${kind.format(tally.average)}$unit", style = body(14.sp, Palette.White))
        if (kind == MetricKind.RECOVERY) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                BandCount(tally.green, "green", Palette.RecoveryHigh)
                BandCount(tally.yellow, "yellow", Palette.RecoveryMid)
                BandCount(tally.red, "red", Palette.RecoveryLow)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Text("Faded days have nothing recorded. Plain numbers without a ring were worn but not scored.", style = body(12.sp, Palette.Faint))
}

@Composable
private fun BandCount(count: Int, name: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text("$count $name", style = label(12.sp))
    }
}

@Composable
private fun CalendarGrid(
    month: YearMonth,
    today: LocalDate,
    kind: MetricKind,
    values: Map<LocalDate, Double?>,
    onOpenDay: (LocalDate) -> Unit,
) {
    monthGrid(month).chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth()) {
            week.forEach { date ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    CalendarCell(date, today, kind, values, onOpenDay)
                }
            }
        }
    }
}

@Composable
private fun CalendarCell(
    date: LocalDate?,
    today: LocalDate,
    kind: MetricKind,
    values: Map<LocalDate, Double?>,
    onOpenDay: (LocalDate) -> Unit,
) {
    // Blanks, future days and days without a row stay empty rather than showing zero.
    if (date == null) {
        Spacer(Modifier.size(Space.touch))
        return
    }
    // Future days and days with nothing recorded show their number, dimmed, so the grid reads as a calendar.
    if (date > today || !values.containsKey(date)) {
        MonthCell(day = date.day, fraction = null, color = Palette.Faint, today = date == today, enabled = false, onClick = {})
        return
    }
    val score = values[date]
    MonthCell(
        day = date.day,
        fraction = score?.let { calendarFraction(kind, it) },
        color = kind.calendarColor(score),
        today = date == today,
        onClick = { onOpenDay(date) },
    )
}

@Composable
private fun TrendBody(
    kind: MetricKind,
    trend: MetricTrend,
    canShowNext: Boolean,
    onShift: (Int) -> Unit,
    onOpenDay: ((LocalDate) -> Unit)?,
    yourRange: @Composable () -> Unit,
) {
    val bars = trend.bars()
    val isWeek = trend.range == TrendRange.WEEK
    val daily = bars.all { it.from == it.to }
    val readings = bars.map { bar ->
        bar.value?.let { kind.withUnit(it) + if (daily) "" else " average, ${bar.from.shortDate("d MMM")} to ${bar.to.shortDate("d MMM")}" } ?: ""
    }
    Card(
        title = windowLabel(trend.window),
        trailing = {
            Row {
                IconButton(Glyph.ChevronLeft, "Earlier", onClick = { onShift(-1) })
                IconButton(
                    Glyph.ChevronRight, "Later",
                    tint = if (canShowNext) Palette.White else Palette.Ghost, enabled = canShowNext, onClick = { onShift(1) },
                )
            }
        },
    ) {
        WeekBars(
            values = bars.map { bar -> bar.value?.let { kind.barHeight(it).toFloat() } },
            labels = bars.mapIndexed { index, bar ->
                when {
                    isWeek -> bar.from.narrowDay()
                    daily -> if (index % 5 == 0) bar.from.day.toString() else ""
                    index == 0 || bars[index - 1].from.month != bar.from.month -> bar.from.shortDate("MMM").take(3)
                    else -> ""
                }
            },
            max = maxOf(bars.mapNotNull { bar -> bar.value?.let(kind::barHeight) }.maxOrNull() ?: 0.0, 1.0).toFloat(),
            colors = bars.map { bar ->
                kind.barColor(bar.value)
            },
            captions = if (isWeek) bars.map { bar -> bar.value?.let { kind.format(it) } ?: "" } else bars.map { "" },
            dates = if (daily) bars.map { it.from } else null,
            readings = readings,
            selected = if (canShowNext) -1 else bars.lastIndex,
            onOpen = if (daily && onOpenDay != null) ({ onOpenDay(bars[it].from) }) else null,
        )
    }
    yourRange()
    val unit = kind.unit().takeIf { it.isNotEmpty() && it != "%" && !kind.isDuration() }
    Card(title = if (unit == null) "Summary" else "Summary · $unit") {
        Row(Modifier.fillMaxWidth()) {
            SummaryFigure(trend.stats.min, "Low", kind, Alignment.Start, Modifier.weight(1f))
            SummaryFigure(trend.stats.average, "Average", kind, Alignment.CenterHorizontally, Modifier.weight(1f))
            SummaryFigure(trend.stats.max, "High", kind, Alignment.End, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        ChangeLine(kind, trend)
    }
    val withValues = trend.points.filter { it.value != null }.asReversed()
    if (daily) Card(title = "Days") {
        if (withValues.isEmpty()) {
            Text("No readings in this period.", style = body(14.sp))
        }
        withValues.forEach { point ->
            ListRow(
                title = dateTitle(point.date, trend.window.to),
                value = point.value?.let { kind.withUnit(it) },
                onClick = onOpenDay?.let { open -> { open(point.date) } },
            )
        }
    }
}

/** One of the three summary numbers. The unit sits in the card title, so the number stays short. */
@Composable
private fun SummaryFigure(value: Double?, caption: String, kind: MetricKind, align: Alignment.Horizontal, modifier: Modifier) {
    Column(modifier, horizontalAlignment = align) {
        val text = value?.let { kind.format(it) + if (kind.unit() == "%") "%" else "" }
        Text(text ?: "–", style = number(26.sp, if (text == null) Palette.Faint else Palette.White), maxLines = 1)
        Text(caption, style = label(10.sp, Palette.Faint))
    }
}

@Composable
private fun ChangeLine(kind: MetricKind, trend: MetricTrend) {
    val span = "${trend.range.days} days"
    val change = trend.change
    if (change == null) {
        Text(
            "Not enough readings in the previous $span to compare.",
            style = body(14.sp),
        )
        return
    }
    // A deviation sits either side of zero, so a share of it says nothing.
    val percent = change.percent.takeIf { kind != MetricKind.SKIN_TEMPERATURE }
    val text = if (percent != null) {
        "${signed(percent)}% against the previous $span"
    } else {
        val delta = listOf(signed(change.delta), kind.unit()).filter { it.isNotEmpty() }.joinToString(" ")
        "$delta against the previous $span"
    }
    Text(text, style = body(14.sp, Palette.White))
}

@Composable
private fun RecapBody(recap: WeeklyRecap) {
    val hasAny = recap.averageRecovery.value != null ||
        recap.averageStrain.value != null ||
        recap.averageSleepPerformance.value != null ||
        recap.averageHrvMs.value != null ||
        recap.sleepDebt.value != null
    if (!hasAny) {
        EmptyState(
            glyph = Glyph.Calendar,
            heading = "Not enough data for a recap",
            text = "A recap appears once the strap has recorded a few days this week. " +
                "Keep wearing it and check back.",
        )
        return
    }
    Card(title = "Averages") {
        StatRow(
            name = "Recovery",
            value = recap.averageRecovery.value?.let { "${it.decimal(0)}%" },
            absent = recap.averageRecovery.absentReason,
        )
        StatRow(
            name = "Strain",
            value = recap.averageStrain.value?.decimal(1),
            absent = recap.averageStrain.absentReason,
        )
        StatRow(
            name = "Sleep performance",
            value = recap.averageSleepPerformance.value?.let { "${it.decimal(0)}%" },
            absent = recap.averageSleepPerformance.absentReason,
        )
        StatRow(
            name = "HRV",
            value = recap.averageHrvMs.value?.decimal(0),
            unit = "ms",
            absent = recap.averageHrvMs.absentReason,
        )
        StatRow(
            name = "Sleep debt at the end of the week",
            value = recap.sleepDebt.value?.hoursMinutes(),
            note = "${recap.days.count { it.sleep.present }} of 7 nights tracked",
            absent = recap.sleepDebt.absentReason,
        )
    }
    Card(title = "Recovery by day") {
        if (recap.days.isNotEmpty()) {
            WeekBars(
                values = recap.days.map { it.recovery.score.value?.toFloat() },
                labels = recap.days.map { it.date.narrowDay() },
                max = 100f,
                colors = recap.days.map { Palette.recovery(it.recovery.score.value) },
                captions = recap.days.map { day -> day.recovery.score.value?.let { "${it}%" } ?: "" },
                dates = recap.days.map { it.date },
            )
        }
        StatRow(
            name = "Days with readings",
            value = recap.days.count { day -> MetricKind.values().any { day.metricValue(it).present } }.toString(),
        )
    }
}

@Composable
private fun RecordCard(group: RecordGroup) {
    Card(title = group.kind.label()) {
        group.records.forEach { record ->
            ListRow(
                title = group.kind.withUnit(record.value),
                subtitle = record.date.shortDate(),
            )
        }
    }
}

/** Joins a value and its unit. Percent sits against the number; durations already read as hours and minutes. */
private fun joinUnit(value: String, unit: String, durationValue: Boolean = false): String = when {
    durationValue || unit.isEmpty() -> value
    unit == "%" -> value + unit
    else -> "$value $unit"
}

private fun MetricKind.withUnit(value: Double): String = joinUnit(format(value), unit(), isDuration())

private fun RecordKind.withUnit(value: Double): String = joinUnit(format(value), unit(), isDuration())

private fun signed(value: Double): String = (if (value > 0) "+" else "") + value.decimal(1)

private fun monthTitle(month: YearMonth): String =
    DatePattern("MMMM yyyy", defaultLocale()).format(month)

private fun weekLabel(weekStart: LocalDate): String =
    "${weekStart.shortDate("d MMM")} to ${weekStart.plus(6, DateTimeUnit.DAY).shortDate("d MMM")}"

private fun windowLabel(window: DayWindow): String {
    val pattern = if (window.from.year == window.to.year) "d MMM" else "d MMM yyyy"
    return "${window.from.shortDate(pattern)} to ${window.to.shortDate(pattern)}"
}

private fun LocalDate.shortDate(pattern: String = "d MMM yyyy"): String =
    DatePattern(pattern, defaultLocale()).format(this)

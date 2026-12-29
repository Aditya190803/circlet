package app.circlet.ui.workout

import app.circlet.core.Strain
import app.circlet.ui.design.fullDay
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import app.circlet.ui.design.scrubSlot
import app.circlet.ui.design.scrub
import app.circlet.ui.design.ShareSheet
import app.circlet.ui.design.SCRUB_HINT
import app.circlet.ui.design.IconButton
import app.circlet.core.Sport
import app.circlet.core.DistanceUnit
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlin.math.roundToInt
import app.circlet.ui.design.ScaleGutter
import app.circlet.ui.design.pressable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import app.circlet.ui.design.minutesWords
import app.circlet.ui.design.secondsFrom
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.circlet.ui.LocalAppContainer
import app.circlet.ui.LocalHost
import app.circlet.core.Route
import app.circlet.core.RoutePoint
import app.circlet.core.routeKind
import app.circlet.core.Activity
import app.circlet.core.ActivitySource
import app.circlet.core.Outcome
import app.circlet.ui.LocalMessenger
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.truncateToMinutes
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.ErrorState
import app.circlet.ui.design.Figure
import app.circlet.ui.design.glyph
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.Space
import app.circlet.ui.design.body
import app.circlet.ui.design.dateTitle
import app.circlet.ui.design.decimal
import app.circlet.ui.design.grouped
import app.circlet.ui.design.label
import app.circlet.ui.design.TimeFormat
import app.circlet.ui.design.QuietButton
import app.circlet.ui.design.TextEntry
import app.circlet.ui.design.words
import app.circlet.ui.state.Loadable
import app.circlet.ui.state.containerViewModel
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextAlign
import app.circlet.ui.design.SmallButton
import app.circlet.ui.design.number
import app.circlet.ui.design.DatePattern
import app.circlet.ui.design.usLocale
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import app.circlet.ui.design.AbsentDash
import app.circlet.ui.design.Icon
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.caps
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn

/** Longer than the Undo button stays up, so a route is only deleted once it cannot be asked for. */
private const val UNDO_WINDOW_MS = 10_000L

@Composable
fun ActivityDetailScreen(activityId: String, date: LocalDate, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val routeFiles = LocalHost.current.routeFiles
    val vm = containerViewModel { container, _ -> ActivityDetailViewModel(container.metrics, container.workouts, routeFiles) }
    val state by vm.state.collectAsStateWithLifecycle()
    val dayHeartRate by vm.dayHeartRate.collectAsStateWithLifecycle()
    val usual by vm.usual.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    val format = LocalTimeFormat.current
    val today = Clock.System.todayIn(format.zone)
    var confirming by remember { mutableStateOf(false) }
    var changingSport by remember { mutableStateOf(false) }
    var editingTime by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ready = (state as? Loadable.Ready<Activity>)?.value
    var route by remember(activityId, ready?.sport) { mutableStateOf<List<RoutePoint>?>(null) }
    androidx.compose.runtime.LaunchedEffect(activityId, ready?.sport) {
        route = ready?.let { vm.route(activityId, it.sport) }
    }
    val exportGpx = rememberGpxSaver(
        gpx = {
            val points = route
            if (ready == null || points == null) null else Route.gpx("${ready.sport.label()} ${format.range(ready.start, ready.end)}", points)
        },
        onSaved = { saved -> messenger.show(if (saved) "GPX saved" else "The GPX file could not be saved.") },
    )
    LaunchedEffect(activityId, date) { vm.open(activityId, date) }
    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }
    LaunchedEffect(vm) {
        vm.deleted.collect { gone ->
            onBack()
            // The messenger outlives this screen, so Undo works after it has closed.
            val forgetRoute = container.scope.launch {
                delay(UNDO_WINDOW_MS)
                routeFiles.delete(gone.id)
            }
            messenger.offer("Activity deleted", "Undo") {
                forgetRoute.cancel()
                container.scope.launch { container.workouts.restore(gone) }
            }
        }
    }
    val preferences by container.settings.settings.collectAsStateWithLifecycle()
    val zones = containerViewModel { c, _ -> ZoneBoundsViewModel(c) }
    val bounds by zones.bounds.collectAsStateWithLifecycle()
    var sharing by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        DetailHeader(
            dateTitle(date, today), onBack = onBack,
            action = { if (ready != null) IconButton(Glyph.Share, "Share", Palette.Dim) { sharing = true } },
        )
        ScreenColumn {
            when (val current = state) {
                Loadable.Loading -> Card("Activity") {
                    Skeleton(Modifier.fillMaxWidth().height(14.dp))
                    Spacer(Modifier.height(10.dp))
                    Skeleton(Modifier.fillMaxWidth(0.6f).height(14.dp))
                }
                is Loadable.Failed -> ErrorState(current.message, onRetry = null)
                is Loadable.Ready<Activity> -> ActivityBody(
                    activity = current.value,
                    heartRate = workoutMinutes(dayHeartRate, current.value, date, format),
                    format = format,
                    bounds = bounds,
                    usual = usual,
                ) {
                    route?.let { track ->
                        RouteCard(current.value, track, preferences.distance) {
                            exportGpx("circlet-${current.value.sport.name.lowercase()}-${current.value.start.toLocalDateTime(format.zone).date}.gpx")
                        }
                    }
                    if (current.value.sport == Sport.STRENGTH) StrengthCard(activityId)
                }
            }
            if (ready != null) {
                SecondaryButton("Change sport") { changingSport = true }
                SecondaryButton("Edit time") { editingTime = true }
                SecondaryButton("Delete activity") { confirming = true }
            }
        }
    }

    if (changingSport && ready != null) {
        var query by remember { mutableStateOf("") }
        Sheet(title = "Change sport", onDismiss = { changingSport = false }) {
            TextEntry(query, "Sport", placeholder = "Search sports") { query = it }
            Spacer(Modifier.height(Space.xs))
            filterSports(query).forEach { pick ->
                QuietButton(pick.label()) {
                    changingSport = false
                    scope.launch {
                        when (val result = container.workouts.edit(ready.copy(sport = pick))) {
                            is Outcome.Ok -> Unit
                            is Outcome.Err -> messenger.show(result.error.words())
                        }
                    }
                }
            }
        }
    }

    if (editingTime && ready != null) {
        val now = remember { Clock.System.now() }
        var startAt by remember { mutableStateOf(ready.start.truncateToMinutes()) }
        var endAt by remember { mutableStateOf(ready.end.truncateToMinutes()) }
        val problem = timeProblem(startAt, endAt, now)
        Sheet(title = "Edit time", onDismiss = { editingTime = false }) {
            TimeStepper("Start", startAt, null, format) { startAt = it }
            Spacer(Modifier.height(Space.md))
            TimeStepper("End", endAt, startAt, format) { endAt = it }
            Spacer(Modifier.height(Space.md))
            if (problem == null) {
                Text("Duration  ${minutesWords((endAt - startAt).inWholeMinutes)}", style = label(12.sp, Palette.Dim))
            } else {
                Text(problem.sentence(), style = body(14.sp, Palette.Warn))
            }
            Spacer(Modifier.height(Space.md))
            PrimaryButton("Save", enabled = problem == null) {
                editingTime = false
                scope.launch {
                    when (val result = container.workouts.edit(ready.copy(start = startAt, end = endAt))) {
                        is Outcome.Ok -> Unit
                        is Outcome.Err -> messenger.show(result.error.words())
                    }
                }
            }
        }
    }

    if (sharing && ready != null) {
        ShareSheet(
            ready.sport.label(), "${date.fullDay()}, ${format.range(ready.start, ready.end)}",
            "circlet-${ready.sport.name.lowercase()}-$date.png", onDismiss = { sharing = false },
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Figure(ready.strain.value?.decimal(), "Strain", Palette.Strain)
                Figure((ready.end - ready.start).hoursMinutes(), "Duration")
                Figure(ready.averageHeartRateBpm.value?.toString(), "Avg bpm")
                Figure(ready.calories.value?.grouped(), "kcal", alignEnd = true)
            }
            Spacer(Modifier.height(14.dp))
            val minutes = workoutMinutes(dayHeartRate, ready, date, format)
            if (minutes.count { it != null } >= 2) WorkoutHeartChart(minutes, bounds, ready.start, format, interactive = false)
        }
    }

    if (confirming) {
        Sheet(title = "Delete this activity?", onDismiss = { confirming = false }) {
            Text(
                "It is taken off this day. Your heart rate for that time is kept, and you can undo this for a few seconds.",
                style = body(14.sp, Palette.Dim),
            )
            Spacer(Modifier.height(Space.md))
            PrimaryButton("Delete", danger = true) {
                confirming = false
                vm.delete()
            }
            Spacer(Modifier.height(Space.xs))
            SecondaryButton("Keep activity") { confirming = false }
        }
    }
}

@Composable
private fun RouteCard(activity: Activity, points: List<RoutePoint>, unit: DistanceUnit, onExport: () -> Unit) {
    val metres = Route.distanceM(points)
    val kind = activity.sport.routeKind()
    val moving = (activity.end - activity.start).inWholeSeconds - activity.pausedSeconds
    val pace = kind?.let { RoutePace.of(it, metres, moving, unit) }
    Card("Route") {
        Row(Modifier.fillMaxWidth()) {
            Figure(value = distanceIn(unit, metres), caption = "Distance ${unit.short()}", modifier = Modifier.weight(1f))
            Figure(
                value = pace?.value,
                caption = "Avg ${pace?.unit.orEmpty()}".trim(),
                alignEnd = true,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(Space.sm))
        RouteTrack(points)
        Spacer(Modifier.height(Space.sm))
        SecondaryButton("Export GPX", onClick = onExport)
    }
}

@Composable
private fun ActivityBody(
    activity: Activity, heartRate: List<Int?>, format: TimeFormat, bounds: List<Int>?, usual: ActivityUsual?,
    done: @Composable () -> Unit,
) {
    var zone by remember(activity.id) { mutableStateOf<Int?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(activity.sport.glyph(), Palette.White, 28.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(activity.sport.label().uppercase(), style = caps(12.sp))
            Text(format.range(activity.start, activity.end), style = label(11.sp, Palette.Dim))
        }
        Text(
            source(activity),
            style = label(11.sp, Palette.Dim),
            modifier = Modifier
                .border(1.dp, Palette.Ghost, Shapes.chip)
                .padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
    Row(Modifier.fillMaxWidth()) {
        val strain = activity.strain.value
        Column(Modifier.weight(1f)) {
            if (strain == null) AbsentDash(Modifier.padding(vertical = 12.dp)) else Text(strain.decimal(), style = number(34.sp, Palette.Strain))
            Text("ACTIVITY STRAIN", style = caps(10.sp, Palette.Dim))
            if (strain != null && usual?.strain != null) {
                Text(
                    "Usually ${usual.strain.decimal()} over your last ${usual.count}",
                    style = label(12.sp, Palette.Faint), modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text((activity.end - activity.start).hoursMinutes(), style = number(34.sp))
            Text("DURATION", style = caps(10.sp, Palette.Dim))
        }
    }
    done()
    if (heartRate.count { it != null } >= 2) {
        Column {
            WorkoutHeartChart(heartRate, bounds, activity.start, format, zone = zone)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp, end = ScaleGutter), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(format.time(activity.start), style = number(10.sp))
                Text(format.time(activity.end), style = number(10.sp))
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Text("KEY STATISTICS", style = caps(11.sp), modifier = Modifier.weight(1f))
    }
    val stats = listOfNotNull(
        Stat(Glyph.Flame, "Calories", activity.calories.value?.grouped(), "cals", usual?.calories?.roundToInt()?.grouped()),
        Stat(Glyph.Heart, "Avg HR", activity.averageHeartRateBpm.value?.toString(), "bpm", usual?.averageBpm?.roundToInt()?.toString()),
        Stat(Glyph.Pulse, "Max HR", activity.maxHeartRateBpm.value?.toString(), "bpm"),
        activity.heartRateRecovery?.dropBpm?.value?.let { Stat(Glyph.Heart, "HR drop after", it.toString(), "bpm") },
    )
    stats.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { KeyStat(it, Modifier.weight(1f)) }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("TIME IN ZONES", style = caps(11.sp), modifier = Modifier.weight(1f))
    }
    ZoneRows(activity, bounds, zone, usual?.zoneShares.orEmpty()) { zone = if (zone == it) null else it }
}

private class Stat(val glyph: Glyph, val name: String, val value: String?, val unit: String, val usual: String? = null)

@Composable
private fun KeyStat(stat: Stat, modifier: Modifier) {
    Column(
        modifier
            .clip(Shapes.card)
            .background(Palette.CardFill)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(stat.glyph, Palette.Dim, 18.dp)
            Spacer(Modifier.width(8.dp))
            Text(stat.name.uppercase(), style = caps(9.5.sp, Palette.Dim))
        }
        Spacer(Modifier.height(16.dp))
        if (stat.value == null) AbsentDash(Modifier.padding(vertical = 10.dp)) else Row(verticalAlignment = Alignment.Bottom) {
            Text(stat.value, style = number(28.sp))
            Text(" ${stat.unit}", style = label(12.sp, Palette.White), modifier = Modifier.padding(bottom = 5.dp))
        }
        if (stat.usual != null) Text("Usually ${stat.usual}", style = label(11.sp, Palette.Faint))
    }
}

/** Top zone first, with its heart rates and its share of the activity. Tapping one shows on the chart when it happened. */
@Composable
private fun ZoneRows(activity: Activity, bounds: List<Int>?, selected: Int?, usual: List<Float>, onSelect: (Int) -> Unit) {
    val zones = activity.zoneMinutes?.minutes
    val total = (zones?.sum() ?: 0).coerceAtLeast(1)
    Card {
        for (zone in 5 downTo 0) {
            val minutes = zones?.getOrNull(zone)
            val share = (minutes ?: 0).toFloat() / total
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(Shapes.chip)
                    .background(if (selected == zone) Palette.CardRaised else Color.Transparent)
                    .pressable(enabled = share > 0f, role = Role.Button, onClickLabel = "Show zone $zone on the chart") { onSelect(zone) }
                    .alpha(if (share > 0f) 1f else 0.5f)
                    .padding(horizontal = 8.dp, vertical = 9.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ZONE $zone", style = caps(10.5.sp))
                    if (bounds != null) Text("  ${zoneBpm(zone, bounds)}", style = label(11.sp, Palette.Faint))
                    Spacer(Modifier.weight(1f))
                    if (share > 0f) Text("${(share * 100).roundToInt()}%   ", style = label(11.sp, Palette.Dim))
                    if (minutes == null) AbsentDash() else Text(hoursMinutes(minutes), style = number(14.sp))
                }
                // A zone that was never reached needs no empty bar.
                if (share > 0f) {
                    Spacer(Modifier.height(7.dp))
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(Shapes.pill).background(Palette.Track)) {
                        Box(Modifier.fillMaxWidth(share).height(8.dp).clip(Shapes.pill).background(Palette.Zones[zone]))
                        val typical = usual.getOrNull(zone)
                        if (typical != null && typical > 0.01f) {
                            Row(Modifier.fillMaxWidth(typical).height(8.dp), horizontalArrangement = Arrangement.End) {
                                Box(Modifier.width(2.dp).height(8.dp).background(Palette.White))
                            }
                        }
                    }
                }
            }
        }
        if (usual.isNotEmpty()) Text("The small mark is your usual share.", style = label(11.sp, Palette.Faint), modifier = Modifier.padding(start = 8.dp, top = 6.dp))
    }
}

/** The slice of a day's per-minute heart rate that falls inside [activity]. */
private fun workoutMinutes(day: List<Int?>, activity: Activity, date: LocalDate, format: TimeFormat): List<Int?> {
    val dayStart = date.atStartOfDayIn(format.zone)
    val from = (secondsFrom(dayStart, activity.start) / 60).toInt().coerceIn(0, day.size)
    val to = (secondsFrom(dayStart, activity.end) / 60 + 1).toInt().coerceIn(from, day.size)
    return day.subList(from, to)
}

/**
 * Heart rate across the activity in one colour, with a thin labelled line where each zone begins.
 * [zone] shades that zone and brightens the time spent in it. Gaps where the strap had no reading
 * are left open. Tap or drag to read a minute.
 */
@Composable
private fun WorkoutHeartChart(
    minutes: List<Int?>, bounds: List<Int>?, start: Instant, format: TimeFormat, interactive: Boolean = true, zone: Int? = null,
) {
    val valid = minutes.filterNotNull()
    val low = valid.min() - 5f
    val high = valid.max() + 5f
    var touch by remember(minutes.size) { mutableStateOf<Float?>(null) }
    val filled = remember(minutes) { minutes.indices.filter { minutes[it] != null }.toSet() }
    val held = touch?.let { scrubSlot(filled, it, minutes.size) }
    val measurer = rememberTextMeasurer()
    val mark = label(10.sp, Palette.Faint)
    if (interactive) {
        Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
            val bpm = held?.let { minutes[it] }
            if (bpm == null) {
                Text(SCRUB_HINT, style = label(11.sp, Palette.Faint))
            } else {
                Text("$bpm bpm", style = number(15.sp))
                val within = bounds?.let { " · Zone ${zoneAt(bpm, it)}" }.orEmpty()
                Text("  ${format.time(start + (held * 60).seconds)}$within", style = label(11.5.sp))
            }
        }
    }
    val summary = "Heart rate through the activity, from ${valid.min()} to ${valid.max()} beats per minute"
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(170.dp)
            .then(if (interactive) Modifier.scrub(minutes.size, ScaleGutter) { touch = it } else Modifier)
            .semantics { contentDescription = summary },
    ) {
        val plot = size.width - ScaleGutter.toPx()
        val step = plot / (minutes.size - 1).coerceAtLeast(1)
        fun y(bpm: Float) = size.height * (1f - (bpm - low) / (high - low))
        if (bounds != null && zone != null) {
            val top = if (zone >= 5) high else bounds[zone].toFloat().coerceIn(low, high)
            val bottom = if (zone == 0) low else bounds[zone - 1].toFloat().coerceIn(low, high)
            drawRect(Palette.Strain.copy(alpha = 0.14f), Offset(0f, y(top)), Size(plot, y(bottom) - y(top)))
        }
        bounds?.take(5)?.forEachIndexed { i, bound ->
            if (bound > low && bound < high) {
                val at = y(bound.toFloat())
                drawLine(Palette.Ghost, Offset(0f, at), Offset(plot, at), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                val text = measurer.measure("Z${i + 1}", mark)
                drawText(text, topLeft = Offset(size.width - text.size.width, (at - text.size.height / 2f).coerceIn(0f, size.height - text.size.height)))
            }
        }
        val fill = Brush.verticalGradient(listOf(Palette.Strain.copy(alpha = 0.28f), Color.Transparent))
        for (i in 0 until minutes.lastIndex) {
            val from = minutes[i] ?: continue
            val to = minutes[i + 1] ?: continue
            val a = Offset(i * step, y(from.toFloat()))
            val b = Offset((i + 1) * step, y(to.toFloat()))
            val area = Path().apply {
                moveTo(a.x, size.height)
                lineTo(a.x, a.y)
                lineTo(b.x, b.y)
                lineTo(b.x, size.height)
                close()
            }
            drawPath(area, fill)
            val lit = zone == null || bounds == null || zoneAt(from, bounds) == zone
            drawLine(Palette.Strain.copy(alpha = if (lit) 1f else 0.35f), a, b, 2.dp.toPx(), StrokeCap.Round)
        }
        val bpm = held?.let { minutes[it] }
        if (held != null && bpm != null) {
            val at = Offset(held * step, y(bpm.toFloat()))
            drawLine(Palette.Dim, Offset(at.x, 0f), Offset(at.x, size.height), 1.dp.toPx())
            drawCircle(Palette.Card, 6.dp.toPx(), at)
            drawCircle(Palette.Strain, 4.dp.toPx(), at)
        }
    }
}

private fun source(activity: Activity): String =
    if (activity.source == ActivitySource.AUTO) "Detected" else "Logged"

/**
 * One clock time with buttons that move it by one or ten minutes.
 * [dayOf] is the time whose calendar day this one is compared with, to mark a time on another day.
 */
@Composable
internal fun TimeStepper(title: String, at: Instant, dayOf: Instant?, format: TimeFormat, onChange: (Instant) -> Unit) {
    val otherDay = dayOf != null && localDay(at, format.zone) != localDay(dayOf, format.zone)
    Text(if (otherDay) "$title · ${dayLabel(localDay(at, format.zone))}" else title, style = label(12.sp, Palette.Dim))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SmallButton("−10") { onChange(at - 600.seconds) }
        Spacer(Modifier.width(Space.sm))
        SmallButton("−1") { onChange(at - 60.seconds) }
        Text(
            format.time(at),
            style = number(28.sp, Palette.White),
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        SmallButton("+1") { onChange(at + 60.seconds) }
        Spacer(Modifier.width(Space.sm))
        SmallButton("+10") { onChange(at + 600.seconds) }
    }
}

private fun dayLabel(day: LocalDate): String = DatePattern("EEE d MMM", usLocale).format(day)

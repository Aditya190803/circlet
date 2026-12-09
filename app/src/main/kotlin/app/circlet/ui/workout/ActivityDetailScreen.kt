package app.circlet.ui.workout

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.produceState
import app.circlet.AppContainer
import app.circlet.core.Route
import app.circlet.core.RouteKind
import app.circlet.core.RoutePoint
import app.circlet.core.routeKind
import app.circlet.route.RouteStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.circlet.core.AbsentReason
import app.circlet.core.Activity
import app.circlet.core.ActivitySource
import app.circlet.core.Outcome
import app.circlet.ui.LocalMessenger
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.truncateToMinutes
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.ErrorState
import app.circlet.ui.design.Figure
import app.circlet.ui.design.HeroDial
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.glyph
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.Space
import app.circlet.ui.design.ZoneBars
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
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn

@Composable
fun ActivityDetailScreen(activityId: String, date: LocalDate, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm = containerViewModel { container, _ -> ActivityDetailViewModel(container.metrics, container.workouts, RouteStore(context)) }
    val state by vm.state.collectAsStateWithLifecycle()
    val dayHeartRate by vm.dayHeartRate.collectAsStateWithLifecycle()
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
    val exportGpx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) { uri: Uri? ->
        val points = route
        if (uri == null || ready == null || points == null) return@rememberLauncherForActivityResult
        scope.launch {
            val gpx = Route.gpx("${ready.sport.label()} ${format.range(ready.start, ready.end)}", points)
            val saved = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(gpx.toByteArray()) } }.isSuccess
            }
            messenger.show(if (saved) "GPX saved" else "The GPX file could not be saved.")
        }
    }
    LaunchedEffect(activityId, date) { vm.open(activityId, date) }
    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }
    LaunchedEffect(vm) { vm.deleted.collect { onBack() } }

    Column(Modifier.fillMaxSize()) {
        DetailHeader(dateTitle(date, today), onBack = onBack)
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
                )
            }
            val track = route
            if (ready != null && track != null) {
                RouteCard(ready, track) {
                    exportGpx.launch("circlet-${ready.sport.name.lowercase()}-${ready.start.toLocalDateTime(format.zone).date}.gpx")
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
                        when (val result = AppContainer.get(context).workouts.edit(ready.copy(sport = pick))) {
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
                    when (val result = AppContainer.get(context).workouts.edit(ready.copy(start = startAt, end = endAt))) {
                        is Outcome.Ok -> Unit
                        is Outcome.Err -> messenger.show(result.error.words())
                    }
                }
            }
        }
    }

    if (confirming) {
        Sheet(title = "Delete this activity?", onDismiss = { confirming = false }) {
            Text(
                "The activity and its recorded heart rate and strain will be removed. This cannot be undone.",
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
private fun RouteCard(activity: Activity, points: List<RoutePoint>, onExport: () -> Unit) {
    val metres = Route.distanceM(points)
    val kind = activity.sport.routeKind()
    val moving = (activity.end - activity.start).inWholeSeconds - activity.pausedSeconds
    val pace = kind?.let { RoutePace.of(it, metres, moving) }
    Card("Route") {
        Row(Modifier.fillMaxWidth()) {
            Figure(value = distanceKm(metres), caption = "Distance km", modifier = Modifier.weight(1f))
            Figure(
                value = pace?.value,
                caption = if (kind == RouteKind.CYCLING) "Avg km/h" else "Avg min/km",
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
private fun ActivityBody(activity: Activity, heartRate: List<Int?>, format: TimeFormat) {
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
    Column {
        val strain = activity.strain.value
        if (strain == null) AbsentDash(Modifier.padding(vertical = 12.dp)) else Text(strain.decimal(), style = number(26.sp, Palette.Strain))
        Text("ACTIVITY STRAIN", style = caps(10.sp, Palette.Dim))
    }
    if (heartRate.count { it != null } >= 2) {
        Column {
            WorkoutHeartChart(heartRate)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(format.time(activity.start), style = number(10.sp))
                Text(format.time(activity.end), style = number(10.sp))
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("TIME IN ZONES", style = caps(11.sp), modifier = Modifier.weight(1f))
        Text("DURATION ", style = caps(10.sp, Palette.Dim))
        Text((activity.end - activity.start).hoursMinutes(), style = number(15.sp))
    }
    ZoneRows(activity)
    Row(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Text("KEY STATISTICS", style = caps(11.sp), modifier = Modifier.weight(1f))
    }
    val stats = listOfNotNull(
        Triple(Glyph.Flame, "Calories", activity.calories.value?.grouped()?.let { it to "cals" }),
        Triple(Glyph.Heart, "Avg HR", activity.averageHeartRateBpm.value?.let { it.toString() to "bpm" }),
        Triple(Glyph.Pulse, "Max HR", activity.maxHeartRateBpm.value?.let { it.toString() to "bpm" }),
        activity.heartRateRecovery?.dropBpm?.value?.let { Triple(Glyph.Heart, "HR drop after", it.toString() to "bpm") },
    )
    stats.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { (glyph, name, value) -> KeyStat(glyph, name, value, Modifier.weight(1f)) }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun KeyStat(glyph: Glyph, name: String, value: Pair<String, String>?, modifier: Modifier) {
    Column(
        modifier
            .clip(Shapes.card)
            .background(Palette.CardFill)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(glyph, Palette.Dim, 18.dp)
            Spacer(Modifier.width(8.dp))
            Text(name.uppercase(), style = caps(9.5.sp, Palette.Dim))
        }
        Spacer(Modifier.height(16.dp))
        if (value == null) AbsentDash(Modifier.padding(vertical = 10.dp)) else Row(verticalAlignment = Alignment.Bottom) {
            Text(value.first, style = number(28.sp))
            Text(" ${value.second}", style = label(12.sp, Palette.White), modifier = Modifier.padding(bottom = 5.dp))
        }
    }
}

/** WHOOP's zone rows: top zone first, each a card with its share of the workout as a filled, hatched bar. */
@Composable
private fun ZoneRows(activity: Activity) {
    val zones = activity.zoneMinutes?.minutes
    val total = (zones?.sum() ?: 0).coerceAtLeast(1)
    for (zone in 5 downTo 0) {
        val minutes = zones?.getOrNull(zone)
        val share = (minutes ?: 0).toFloat() / total
        Column(
            Modifier
                .fillMaxWidth()
                .alpha(if ((minutes ?: 0) == 0) 0.4f else 1f)
                .clip(Shapes.chip)
                .background(Palette.Card)
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ZONE $zone", style = caps(10.sp))
                Spacer(Modifier.width(8.dp))
                Text("${(share * 100).toInt()}%", style = number(9.5.sp, Palette.Zones[zone]), modifier = Modifier.weight(1f))
                if (minutes == null) AbsentDash() else Text(hoursMinutes(minutes), style = number(14.sp))
            }
            Spacer(Modifier.height(9.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(Shapes.bar)
                    .drawBehind {
                        val gap = 5.dp.toPx()
                        var x = -size.height
                        while (x < size.width) {
                            drawLine(Color(0xFF3B4146), Offset(x, size.height), Offset(x + size.height, 0f), 1.5.dp.toPx())
                            x += gap
                        }
                    },
            ) {
                if (share > 0f) {
                    Box(
                        Modifier
                            .fillMaxWidth(share)
                            .height(14.dp)
                            .clip(Shapes.bar)
                            .background(Palette.Zones[zone]),
                    )
                }
            }
        }
    }
}

/** The slice of a day's per-minute heart rate that falls inside [activity]. */
private fun workoutMinutes(day: List<Int?>, activity: Activity, date: LocalDate, format: TimeFormat): List<Int?> {
    val dayStart = date.atStartOfDayIn(format.zone)
    val from = (secondsFrom(dayStart, activity.start) / 60).toInt().coerceIn(0, day.size)
    val to = (secondsFrom(dayStart, activity.end) / 60 + 1).toInt().coerceIn(from, day.size)
    return day.subList(from, to)
}

/** Heart rate across the workout as a filled line. Gaps where the strap had no reading are left open. */
@Composable
private fun WorkoutHeartChart(minutes: List<Int?>) {
    val valid = minutes.filterNotNull()
    val low = valid.min() - 5f
    val high = valid.max() + 5f
    Canvas(Modifier.fillMaxWidth().height(170.dp)) {
        val step = size.width / (minutes.size - 1).coerceAtLeast(1)
        fun y(bpm: Int) = size.height * (1f - (bpm - low) / (high - low))
        val line = Path()
        var open = false
        minutes.forEachIndexed { i, bpm ->
            if (bpm == null) {
                open = false
            } else {
                if (open) line.lineTo(i * step, y(bpm)) else line.moveTo(i * step, y(bpm))
                open = true
            }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(Palette.Strain.copy(alpha = 0.35f), Color.Transparent)))
        drawPath(line, Palette.Strain, style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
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

private fun dayLabel(day: LocalDate): String = day.toJavaLocalDate().format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.US))

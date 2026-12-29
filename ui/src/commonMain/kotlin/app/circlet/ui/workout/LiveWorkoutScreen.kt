package app.circlet.ui.workout

import app.circlet.ui.design.title
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.KeepScreenOn
import app.circlet.core.Sport
import app.circlet.core.DistanceUnit
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import app.circlet.core.routeKind
import app.circlet.ui.LocalHost
import app.circlet.ui.design.Toggle
import app.circlet.ui.design.ToggleRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.circlet.core.LiveWorkout
import app.circlet.ui.LocalMessenger
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.EmptyState
import app.circlet.ui.design.Figure
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.LiveDot
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.Space
import app.circlet.ui.design.ZoneBars
import app.circlet.ui.design.body
import app.circlet.ui.design.decimal
import app.circlet.ui.design.label
import app.circlet.ui.design.number
import app.circlet.ui.state.containerViewModel

@Composable
fun LiveWorkoutScreen(onBack: () -> Unit, onFinished: (String) -> Unit) {
    val recorder = LocalHost.current.routeRecording
    val vm = containerViewModel { container, _ ->
        LiveWorkoutViewModel(container.workouts, container.time, recorder ?: RouteRecording.None, container.settings, container.records)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val route by vm.route.collectAsStateWithLifecycle()
    val askLocation = rememberLocationRequest {
        if (vm.hasLocationPermission()) vm.setRecordRoute(true)
    }
    val preferences by vm.preferences.collectAsStateWithLifecycle()
    val zones = containerViewModel { container, _ -> ZoneBoundsViewModel(container) }
    val bounds by zones.bounds.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    KeepScreenOn(state is LiveUi.Recording)
    var confirmingFinish by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }
    LaunchedEffect(vm) { vm.finished.collect { onFinished(it) } }

    Column(Modifier.fillMaxSize()) {
        DetailHeader("Live activity", onBack = onBack)
        ScreenColumn(Modifier.weight(1f)) {
            when (val current = state) {
                LiveUi.Loading -> Card("Recording") {
                    Skeleton(Modifier.fillMaxWidth().height(40.dp))
                    Spacer(Modifier.height(Space.sm))
                    Skeleton(Modifier.fillMaxWidth(0.6f).height(14.dp))
                }
                LiveUi.Idle -> EmptyState(
                    Glyph.Run,
                    "No activity running",
                    "Start one with the round button on Home. Its time, heart rate, strain and calories appear here while you record it.",
                )
                is LiveUi.Recording -> {
                    val elapsed = elapsedText(current.elapsed)
                    Recording(current.live, elapsed, bounds)
                    if (current.live.sport == Sport.STRENGTH) StrengthCard(LIVE_SETS)
                    SoFar(current.live)
                    if (recorder != null && current.live.sport.routeKind() != null) {
                        RouteCard(route, preferences.distance, onToggle = { on ->
                            if (!on || vm.hasLocationPermission()) vm.setRecordRoute(on) else askLocation()
                        })
                    }
                    Card("Time in zones") {
                        ZoneBars(current.live.zoneMinutes)
                        Spacer(Modifier.height(Space.sm))
                        ToggleRow("Buzz when the zone changes", preferences.zoneBuzz, "On the strap", onChange = vm::setZoneBuzz)
                    }
                    if (confirmingFinish) {
                        Sheet("Finish this activity?", onDismiss = { confirmingFinish = false }) {
                            Text("$elapsed recorded. It is saved with your activities.", style = body(14.sp, Palette.Dim))
                            Spacer(Modifier.height(Space.lg))
                            PrimaryButton("Finish") {
                                confirmingFinish = false
                                vm.stop()
                            }
                            Spacer(Modifier.height(Space.sm))
                            SecondaryButton("Keep going") { confirmingFinish = false }
                        }
                    }
                }
            }
        }
        (state as? LiveUi.Recording)?.let { current ->
            Divider()
            Row(
                Modifier.fillMaxWidth().background(Palette.BgBottom).padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SecondaryButton(if (current.live.paused) "Resume" else "Pause", shape = Shapes.pill, modifier = Modifier.weight(1f).heightIn(min = 50.dp)) {
                    if (current.live.paused) vm.resume() else vm.pause()
                }
                PrimaryButton("Finish", modifier = Modifier.weight(1f)) { confirmingFinish = true }
            }
        }
    }
}

@Composable
private fun RouteCard(route: LiveRoute, unit: DistanceUnit, onToggle: (Boolean) -> Unit) {
    Card("Route") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Record route", style = label(12.sp, Palette.Dim), modifier = Modifier.weight(1f))
            Toggle(route.recording, "Record route", onChange = onToggle)
        }
        if (route.recording) {
            Spacer(Modifier.height(Space.sm))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Figure(value = if (route.distanceM > 0.0) distanceIn(unit, route.distanceM) else null, caption = "Distance ${unit.short()}")
                Figure(value = route.pace?.value, caption = "PACE ${route.pace?.unit ?: ""}".trim())
            }
        }
    }
}

@Composable
private fun Recording(live: LiveWorkout, elapsedText: String, bounds: List<Int>?) {
    val bpm = live.heartRateBpm
    val zone = if (bpm != null && bounds != null) zoneAt(bpm, bounds) else null
    val tint = zone?.let { Palette.Zones[it] } ?: Palette.Faint
    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            LiveDot(color = if (live.paused) Palette.Warn else Palette.Teal, active = !live.paused)
            Text(live.sport.label(), style = title(16.sp), modifier = Modifier.weight(1f))
            Text(if (live.paused) "Paused" else "Recording", style = label(12.sp, if (live.paused) Palette.Warn else Palette.Faint))
        }
        Text(elapsedText, style = number(56.sp, Palette.White), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .clip(Shapes.card)
                .background(tint.copy(alpha = 0.2f))
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (zone == null) "Zone –" else "Zone $zone", style = number(34.sp))
                val range = if (zone != null && bounds != null) zoneRange(zone, bounds) else "Waiting for heart rate"
                Text(range, style = label(12.sp))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(bpm?.toString() ?: "–", style = number(46.sp))
                Text("bpm", style = label(12.sp))
            }
        }
    }
}

@Composable
private fun SoFar(live: LiveWorkout) {
    Card("So far") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            // A zero strain or calorie count is not yet meaningful, so it is held back until above zero.
            Figure(value = if (live.strain > 0.0) live.strain.decimal() else null, caption = "Strain")
            Figure(value = if (live.caloriesKcal > 0) live.caloriesKcal.toString() else null, caption = "kcal")
            Figure(value = live.averageHeartRateBpm?.toString(), caption = "Avg bpm")
            Figure(value = live.maxHeartRateBpm?.toString(), caption = "Max bpm")
        }
    }
}

/** What a zone covers, such as "132 to 149 bpm". */
internal fun zoneRange(zone: Int, bounds: List<Int>): String = when (zone) {
    0 -> "Under ${bounds.first()} bpm"
    5 -> "${bounds[4]} bpm and up"
    else -> "${bounds[zone - 1]} to ${bounds[zone] - 1} bpm"
}

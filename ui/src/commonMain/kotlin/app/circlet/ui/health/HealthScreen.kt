package app.circlet.ui.health

import app.circlet.ui.trends.spans
import app.circlet.ui.day.swipeDays
import app.circlet.ui.day.DayHeader
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.Healthspan
import app.circlet.core.LinkState
import app.circlet.core.MetricKind
import app.circlet.core.celsius
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.stress.bandMinutes
import app.circlet.ui.day.StressLine
import app.circlet.ui.day.Vital
import app.circlet.ui.day.vitals
import app.circlet.ui.design.AbsentDash
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.body
import app.circlet.ui.design.caps
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.label
import app.circlet.ui.design.number
import app.circlet.ui.design.pressable
import app.circlet.ui.design.format
import app.circlet.ui.state.DayUiState
import app.circlet.ui.state.Loadable
import app.circlet.ui.state.valueOrNull

/** The Health tab: last night's vitals at a glance, stress, heart rate, and the longer views. */
@Composable
fun HealthScreen(
    state: DayUiState,
    onOpenMonitor: () -> Unit,
    onOpenStress: () -> Unit,
    onOpenRecords: () -> Unit,
    onOpenRecap: () -> Unit,
    onOpenBreathe: () -> Unit,
    onOpenMetric: (MetricKind) -> Unit,
    healthspan: Loadable<Healthspan> = Loadable.Loading,
    onOpenHealthspan: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onShift: (Long) -> Unit = {},
    onOpenHeart: () -> Unit = {},
    onOpenCoach: () -> Unit = {},
    onOpenCycle: (() -> Unit)? = null,
) {
    val summary = state.day.valueOrNull
    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.HealthSky)
            .swipeDays(state.isToday, onShift),
    ) {
        Column(Modifier.fillMaxSize()) {
            DayHeader("Health", state.date, state.today, onBack = null, onShift = onShift)
            ScreenColumn {
                HealthspanCard(healthspan, onOpenHealthspan, onOpenProfile)
                Card("Health monitor", onClick = onOpenMonitor, trailing = { Icon(Glyph.ChevronRight, Palette.White, 13.dp) }) {
                    val list = summary?.let(::vitals).orEmpty()
                    Row(Modifier.fillMaxWidth()) {
                        list.forEachIndexed { i, vital ->
                            if (i > 0) Box(Modifier.width(1.dp).height(78.dp).background(Palette.CardLine))
                            VitalColumn(vital, Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    val measured = list.count { it.value != null }
                    val inRange = list.count { it.inRange == true }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(Shapes.chip)
                            .background(Palette.Inset)
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RangeBadge(if (measured == 0) null else inRange == measured, filled = true)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            if (measured == 0) "No data from last night" else "$inRange/$measured metrics within range",
                            style = label(12.5.sp, Palette.White),
                        )
                    }
                }
                Card("Stress monitor", onClick = onOpenStress, trailing = { Icon(Glyph.ChevronRight, Palette.White, 13.dp) }) {
                    val high = summary?.stress?.timeline?.let { bandMinutes(it).high }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.width(110.dp)) {
                            Text(if (state.isToday) "TODAY'S HIGH STRESS" else "HIGH STRESS", style = caps(9.sp, Palette.Dim))
                            Spacer(Modifier.height(6.dp))
                            if (high == null || summary.stress.timeline.isEmpty()) AbsentDash() else Row(verticalAlignment = Alignment.Bottom) {
                                Text(hoursMinutes(high), style = number(22.sp))
                                Text(" hrs", style = label(12.sp, Palette.Dim), modifier = Modifier.padding(bottom = 3.dp))
                            }
                        }
                        StressLine(summary?.stress?.timeline.orEmpty(), Modifier.weight(1f))
                    }
                }
                Card("Heart rate", onClick = onOpenHeart, trailing = { Icon(Glyph.ChevronRight, Palette.White, 13.dp) }) {
                    val strap = state.strap
                    val now = strap.liveHeartRateBpm?.takeIf { it > 0 && strap.link == LinkState.CONNECTED && state.isToday }
                    Row(Modifier.fillMaxWidth()) {
                        HeartFigure("Now", now?.toString(), Modifier.weight(1f))
                        HeartFigure("Resting", summary?.heart?.resting?.bpm?.value?.toString(), Modifier.weight(1f))
                        HeartFigure("Max", summary?.heart?.maxBpm?.value?.toString(), Modifier.weight(1f))
                    }
                }
                Card {
                    ListRow("Ask about your data", Glyph.Bulb, onClick = onOpenCoach)
                    Divider()
                    if (onOpenCycle != null) {
                        ListRow("Cycle", Glyph.Calendar, onClick = onOpenCycle)
                        Divider()
                    }
                    ListRow("Personal records", Glyph.Trophy, onClick = onOpenRecords)
                    Divider()
                    ListRow("Weekly performance", Glyph.Calendar, onClick = onOpenRecap)
                    Divider()
                    ListRow("Breathe", Glyph.Breathing, onClick = onOpenBreathe)
                }
                Text(
                    "Health Monitor and Stress Monitor are not medical devices and cannot diagnose or manage medical conditions. Always consult your doctor for health concerns.",
                    style = body(12.sp, Palette.Faint),
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun VitalColumn(vital: Vital, modifier: Modifier) {
    Column(modifier.padding(vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(vital.glyph, Palette.Dim, 24.dp)
        Spacer(Modifier.height(8.dp))
        Text(vital.short.uppercase(), style = caps(11.sp))
        Spacer(Modifier.height(10.dp))
        RangeBadge(if (vital.value == null) null else vital.inRange)
    }
}

/** A small square: a tick when in range, a mark when outside it, a dash when it cannot be judged. */
@Composable
fun RangeBadge(inRange: Boolean?, filled: Boolean = false) {
    val tint = when (inRange) {
        true -> Palette.Teal
        false -> Palette.Warn
        null -> Palette.Faint
    }
    Box(
        Modifier
            .size(20.dp)
            .clip(Shapes.bar)
            .background(if (filled && inRange != null) tint else tint.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        when (inRange) {
            true -> Icon(Glyph.Check, if (filled) Palette.BgBottom else tint, 12.dp)
            false -> Icon(Glyph.Warning, if (filled) Palette.BgBottom else tint, 12.dp)
            null -> Box(Modifier.size(width = 8.dp, height = 2.dp).background(tint))
        }
    }
}

@Composable
private fun HeartFigure(name: String, value: String?, modifier: Modifier) {
    Column(modifier) {
        Text(name.uppercase(), style = caps(9.sp, Palette.Dim))
        Spacer(Modifier.height(6.dp))
        if (value == null) AbsentDash(Modifier.padding(vertical = 10.dp)) else Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = number(22.sp))
            Text(" bpm", style = label(10.sp, Palette.Dim), modifier = Modifier.padding(bottom = 3.dp))
        }
    }
}

/** One day of heart rate: the curve, then resting, average and highest, and the way to each longer trend. */
@Composable
fun HeartDayScreen(state: DayUiState, onBack: () -> Unit, onShift: (Long) -> Unit, onOpenMetric: (MetricKind) -> Unit) {
    val summary = state.day.valueOrNull
    Column(Modifier.fillMaxSize().swipeDays(state.isToday, onShift)) {
        DayHeader("Heart rate", state.date, state.today, onBack, onShift)
        ScreenColumn {
            Card {
                androidx.compose.runtime.key(state.date) {
                    app.circlet.ui.design.HeartRateChart(
                        summary?.heartRateByMinute.orEmpty(), Palette.Strain, "No heart rate was recorded on this day",
                        loading = state.day is Loadable.Loading,
                        spans = summary?.spans(app.circlet.ui.design.LocalTimeFormat.current.zone).orEmpty(),
                    )
                }
            }
            Card("The day") {
                Row(Modifier.fillMaxWidth()) {
                    HeartFigure("Resting", summary?.heart?.resting?.bpm?.value?.toString(), Modifier.weight(1f))
                    HeartFigure("Average", summary?.heart?.averageBpm?.value?.toString(), Modifier.weight(1f))
                    HeartFigure("Highest", summary?.heart?.maxBpm?.value?.toString(), Modifier.weight(1f))
                }
            }
            Card("Time in zones") { app.circlet.ui.design.ZoneBars(summary?.strain?.zoneMinutes?.takeIf { summary.strain.score.present }) }
            Card("Longer view") {
                ListRow("Resting heart rate", Glyph.Heart, onClick = { onOpenMetric(MetricKind.RESTING_HEART_RATE) })
                Divider()
                ListRow("Heart rate variability", Glyph.Pulse, onClick = { onOpenMetric(MetricKind.HRV) })
            }
        }
    }
}

/** Each overnight vital in its own tile, judged against the user's own normal range. */
@Composable
fun HealthMonitorScreen(state: DayUiState, onBack: () -> Unit, onOpenMetric: (MetricKind) -> Unit) {
    val summary = state.day.valueOrNull
    ScreenColumn {
        app.circlet.ui.day.DetailHeader("Health monitor", onBack = onBack)
        Card("Heart rate") {
            val live = state.strap.liveHeartRateBpm?.takeIf { it > 0 && state.strap.link == LinkState.CONNECTED }
            Row(verticalAlignment = Alignment.Bottom) {
                Icon(Glyph.Heart, Palette.Strain, 20.dp, Modifier.padding(bottom = 8.dp, end = 8.dp))
                if (live == null) AbsentDash(Modifier.padding(vertical = 14.dp)) else Text(live.toString(), style = number(34.sp))
                Text(" BPM", style = caps(10.sp, Palette.Dim), modifier = Modifier.padding(bottom = 6.dp))
            }
            Spacer(Modifier.height(8.dp))
            app.circlet.ui.design.HeartRateChart(
                summary?.heartRateByMinute.orEmpty(), Palette.Strain,
                "Heart rate draws here as the strap syncs",
                spans = summary?.spans(app.circlet.ui.design.LocalTimeFormat.current.zone).orEmpty(),
            )
        }
        val list = summary?.let(::vitals).orEmpty()
        val skin = summary?.skinTemperature
        val celsius = skin?.celsius
        val tiles = list.map { Tile(it.name, it.glyph, it.shown, unitFor(it.kind), it.inRange, it.kind) } +
            Tile("Skin temp", Glyph.Thermometer, celsius?.let { "%.1f".format(it) }, "°C", null, MetricKind.SKIN_TEMPERATURE)
        tiles.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { tile -> VitalTile(tile, Modifier.weight(1f)) { onOpenMetric(tile.kind) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Text(
            "Ranges come from your own recent nights. Circlet measures these while you sleep, so wear your strap to bed to keep them current.",
            style = body(12.sp, Palette.Faint),
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

private class Tile(val name: String, val glyph: Glyph, val value: String?, val unit: String, val inRange: Boolean?, val kind: MetricKind)

private fun unitFor(kind: MetricKind) = when (kind) {
    MetricKind.RESPIRATORY_RATE -> "rpm"
    MetricKind.RESTING_HEART_RATE -> "bpm"
    MetricKind.HRV -> "ms"
    else -> ""
}

@Composable
private fun VitalTile(tile: Tile, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .heightIn(min = 150.dp)
            .clip(Shapes.card)
            .background(Palette.CardFill)
            .border(1.dp, Palette.CardRim, Shapes.card)
            .pressable(pressedScale = 0.965f, role = Role.Button, onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(tile.glyph, Palette.Dim, 20.dp)
            Spacer(Modifier.width(8.dp))
            Text(tile.name.uppercase(), style = caps(9.5.sp), modifier = Modifier.padding(top = 3.dp))
        }
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(30.dp))
        if (tile.value == null) AbsentDash(Modifier.padding(vertical = 12.dp)) else Row(verticalAlignment = Alignment.Bottom) {
            Text(tile.value, style = number(30.sp))
            Text(" ${tile.unit}", style = label(12.sp, Palette.Dim), modifier = Modifier.padding(bottom = 5.dp))
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .clip(Shapes.bar)
                .background(Palette.Inset)
                .padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tint = when (tile.inRange) {
                true -> Palette.Teal
                false -> Palette.Warn
                null -> Palette.Faint
            }
            Box(Modifier.size(7.dp).clip(Shapes.pill).background(tint))
            Spacer(Modifier.width(6.dp))
            Text(
                when {
                    tile.value == null -> "No data"
                    tile.inRange == true -> "Within range"
                    tile.inRange == false -> "Outside range"
                    else -> "Building your range"
                },
                style = label(11.sp, Palette.Dim),
            )
        }
    }
}

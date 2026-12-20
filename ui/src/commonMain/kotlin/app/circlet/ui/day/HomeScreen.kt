package app.circlet.ui.day

import app.circlet.ui.design.stressOnThree
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.Confidence
import app.circlet.core.DaySummary
import app.circlet.core.LinkState
import app.circlet.core.LiveWorkout
import app.circlet.core.MetricKind
import app.circlet.core.WellnessKind
import app.circlet.ui.design.Card
import app.circlet.ui.design.EaseOutCubic
import app.circlet.ui.design.ErrorState
import app.circlet.ui.design.GhostRow
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.HeartRateChart
import app.circlet.ui.design.Icon
import app.circlet.ui.design.LiveDot
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.MetricDial
import app.circlet.ui.design.NoticeCard
import app.circlet.ui.design.Palette
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.Sweep
import app.circlet.ui.design.TileRow
import app.circlet.ui.design.AbsentDash
import app.circlet.ui.design.body
import app.circlet.ui.design.caps
import app.circlet.ui.design.decimal
import app.circlet.ui.design.glyph
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.label
import app.circlet.ui.design.number
import app.circlet.ui.design.pressable
import app.circlet.ui.design.springGentle
import app.circlet.ui.design.title
import app.circlet.ui.design.wordmark
import app.circlet.ui.design.words
import app.circlet.ui.design.format
import app.circlet.ui.state.BASELINE_NIGHTS
import app.circlet.ui.state.DayUiState
import app.circlet.ui.state.Loadable
import app.circlet.ui.state.Notice
import app.circlet.ui.state.valueOrNull

/** The three screens a dial or a row on Home opens. */
enum class DayScreen { SLEEP, RECOVERY, STRAIN }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: DayUiState,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onShift: (Long) -> Unit,
    onOpen: (DayScreen) -> Unit,
    onNotice: (Notice) -> Unit,
    onRetry: () -> Unit,
    onProfile: () -> Unit,
    onStrap: () -> Unit,
    onOpenActivity: (String) -> Unit = {},
    onOpenAllActivities: () -> Unit = {},
    onOpenMetric: (MetricKind) -> Unit = {},
    live: LiveWorkout? = null,
    onStartWorkout: () -> Unit = {},
    onOpenLive: () -> Unit = {},
    onOpenStress: () -> Unit = {},
    onOpenMonitor: () -> Unit = {},
    onOpenJournal: () -> Unit = {},
    onOpenInsights: () -> Unit = {},
    onOpenAlarms: () -> Unit = {},
) {
    var adding by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val collapsed by remember { derivedStateOf { scroll.value > with(density) { 190.dp.toPx() } } }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        TopBar(state.date, state.today, state.strap, onShift, onProfile, onStrap, refreshing = refreshing, onSync = onRefresh)
        val pull = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = onRefresh,
            state = pull,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pull,
                    isRefreshing = refreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                    containerColor = Palette.CardRaised,
                    color = Palette.Teal,
                )
            },
        ) {
            ScreenColumn(scroll = scroll) {
                val summary = state.day.valueOrNull
                val loading = state.day is Loadable.Loading
                Text(
                    "CIRCLET", style = wordmark(),
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
                Dials(summary, loading, onOpen)
                MonitorTiles(state, summary, onOpenMonitor, onOpenStress)
                if (live != null) LiveWorkoutCard(live, onOpenLive)
                when (val day = state.day) {
                    is Loadable.Failed -> ErrorState(day.message, onRetry)
                    else -> state.notice?.takeUnless { it is Notice.CatchingUp }?.let { DayNotice(it) { onNotice(it) } }
                }
                SectionTitle(
                    "My Day",
                    trailing = {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(Shapes.chip)
                                .background(Palette.White)
                                .pressable(pressedScale = 0.90f, role = Role.Button, onClickLabel = "Add to your day") { adding = true },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Glyph.Plus, Palette.BgBottom, 19.dp) }
                    },
                )
                if (summary != null) DailyOutlook(state, summary, onOpen)
                ActivitiesCard(
                    summary, loading, onOpen, onOpenActivity, onOpenAllActivities,
                    onStartWorkout = onStartWorkout.takeIf { state.isToday && live == null },
                )
                if (state.isToday) TonightCard(summary, onOpenAlarms)
                JournalCard(onOpenJournal, onOpenInsights)
                SectionTitle("My Dashboard")
                Dashboard(state, summary, loading, onOpenMetric)
                StressCard(summary, onOpenStress)
                HeartCard(state, summary, loading)
                StrainRecoveryCard(state)
            }
        }
    }
    AnimatedVisibility(
        collapsed,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { -it / 2 },
        exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { -it / 2 },
    ) {
        MiniDials(state.day.valueOrNull, onOpen)
    }
    }
    if (adding) {
        Sheet("Add to your day", onDismiss = { adding = false }) {
            if (state.isToday && live == null) {
                SecondaryButton("Start activity", glyph = Glyph.Run) { adding = false; onStartWorkout() }
                Spacer(Modifier.height(10.dp))
            }
            SecondaryButton("Add to my journal", glyph = Glyph.Journal) { adding = false; onOpenJournal() }
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Set an alarm", glyph = Glyph.Alarm) { adding = false; onOpenAlarms() }
        }
    }
}

/** A sentence-case heading between groups of cards, with an optional control at its end. */
@Composable
fun SectionTitle(text: String, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 22.dp, bottom = 2.dp)
            .heightIn(min = 36.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = title(19.sp), modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
private fun Dials(summary: DaySummary?, loading: Boolean, onOpen: (DayScreen) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        val sleep = summary?.sleepPerformance?.percent
        MetricDial(
            "Sleep", Glyph.Moon, Palette.Sleep, sleep?.value?.toString(), "%", sleep?.value?.div(100f),
            loading, delayMs = 0,
        ) { onOpen(DayScreen.SLEEP) }
        val recovery = summary?.recovery?.score
        MetricDial(
            "Recovery", Glyph.Pulse, Palette.recovery(recovery?.value), recovery?.value?.toString(), "%", recovery?.value?.div(100f),
            loading, delayMs = 80,
        ) { onOpen(DayScreen.RECOVERY) }
        val strain = summary?.strain?.score
        val target = summary?.targetStrain?.score?.value
        MetricDial(
            "Strain", Glyph.Bolt, Palette.Strain, strain?.value?.decimal(), "", strain?.value?.div(21.0)?.toFloat(),
            loading,
            marker = target?.div(21.0)?.toFloat(),
            band = target?.let { ((it - 1.0) / 21.0).toFloat()..((it + 1.0) / 21.0).toFloat() },
            delayMs = 160,
        ) { onOpen(DayScreen.STRAIN) }
    }
}

/** WHOOP's scrolled header: the three scores as small rings with their names, in place of the top bar. */
@Composable
private fun MiniDials(summary: DaySummary?, onOpen: (DayScreen) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(Palette.BgTop)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val sleep = summary?.sleepPerformance?.percent?.value
        val recovery = summary?.recovery?.score?.value
        val strain = summary?.strain?.score?.value
        MiniDial("Sleep", Palette.Sleep, sleep?.div(100f)) { onOpen(DayScreen.SLEEP) }
        MiniDial("Recovery", Palette.recovery(recovery), recovery?.div(100f)) { onOpen(DayScreen.RECOVERY) }
        MiniDial("Strain", Palette.Strain, strain?.div(21.0)?.toFloat()) { onOpen(DayScreen.STRAIN) }
    }
}

@Composable
private fun MiniDial(title: String, color: Color, fraction: Float?, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(Shapes.chip)
            .pressable(pressedScale = 0.94f, role = Role.Button, onClickLabel = "Open $title", onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val w = 3.dp.toPx()
            val inset = Offset(w / 2, w / 2)
            val arc = Size(size.width - w, size.height - w)
            drawArc(Palette.Track, 0f, 360f, false, inset, arc, style = Stroke(w))
            if (fraction != null) {
                drawArc(color, -90f, 360f * fraction.coerceIn(0f, 1f), false, inset, arc, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(title.uppercase(), style = caps(11.sp))
    }
}

/** The two small cards under the dials: whether last night's vitals sat in range, and the latest stress reading. */
@Composable
private fun MonitorTiles(state: DayUiState, summary: DaySummary?, onOpenMonitor: () -> Unit, onOpenStress: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val vitals = summary?.let(::vitals)
        val measured = vitals?.count { it.value != null } ?: 0
        val inRange = vitals?.count { it.inRange == true } ?: 0
        MonitorTile(
            "Health monitor", Modifier.weight(1f), onOpenMonitor,
            badge = { Icon(if (measured > 0 && inRange == measured) Glyph.Check else Glyph.Info, Palette.Teal, 13.dp) },
            badgeTint = Palette.Teal,
            headline = when {
                measured == 0 -> "No data"
                inRange == measured -> "Within range"
                else -> "Outside range"
            },
            headlineColor = if (measured > 0 && inRange < measured) Palette.Warn else if (measured == 0) Palette.Faint else Palette.Teal,
            detail = if (measured == 0) "Wear it overnight" else "$inRange/$measured Metrics",
        )
        val stress = summary?.stress?.timeline?.lastOrNull()
        val color = stress?.let { Palette.stress(it.score) } ?: Palette.Faint
        val format = LocalTimeFormat.current
        MonitorTile(
            "Stress monitor", Modifier.weight(1f), onOpenStress,
            badge = { Text(stress?.score?.let(::stressOnThree) ?: "–", style = number(10.sp, color)) },
            badgeTint = color,
            headline = stress?.let { stressWord(it.score) } ?: "No data",
            headlineColor = color,
            detail = stress?.let { format.time(it.at) } ?: if (state.isToday) "Updates as you wear it" else "Nothing recorded",
        )
    }
}

internal fun stressWord(score: Double) = when {
    score >= 67 -> "High"
    score >= 34 -> "Medium"
    else -> "Low"
}

@Composable
private fun MonitorTile(
    name: String,
    modifier: Modifier,
    onClick: () -> Unit,
    badge: @Composable () -> Unit,
    badgeTint: Color,
    headline: String,
    headlineColor: Color,
    detail: String,
) {
    Column(
        modifier
            .clip(Shapes.card)
            .background(Brush.verticalGradient(listOf(Color(0xFF303539), Color(0xFF2B3034))))
            .border(1.dp, Palette.CardRim, Shapes.card)
            .pressable(pressedScale = 0.965f, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name.uppercase(), style = caps(10.5.sp), maxLines = 1)
            Icon(Glyph.ChevronRight, Palette.White, 10.dp, Modifier.padding(start = 5.dp))
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(Shapes.bar)
                    .background(badgeTint.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) { badge() }
            Spacer(Modifier.width(9.dp))
            Column {
                Text(headline.uppercase(), style = caps(9.5.sp, headlineColor), maxLines = 1)
                Text(detail, style = label(11.sp, Palette.Dim), maxLines = 1)
            }
        }
    }
}

/** The gradient pill under My Day. It opens to say what today's numbers mean together. */
@Composable
private fun DailyOutlook(state: DayUiState, summary: DaySummary, onOpen: (DayScreen) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (open) 90f else 0f,
        animationSpec = tween(240, easing = EaseOutCubic),
        label = "outlookChevron",
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedOutlook)
            .background(Brush.horizontalGradient(listOf(Color(0xFF887D6F), Color(0xFF6B6F6E), Color(0xFF4A5B68))))
            .border(1.dp, Palette.CardRim, RoundedOutlook),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .pressable(pressedScale = 0.985f, role = Role.Button, onClickLabel = if (open) "Hide" else "Show") { open = !open }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Glyph.Sun, Palette.White, 21.dp)
            Spacer(Modifier.width(12.dp))
            Text("Your Daily Outlook", style = title(14.5.sp), modifier = Modifier.weight(1f))
            Icon(Glyph.ChevronRight, Palette.White, 14.dp, Modifier.rotate(chevronRotation))
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(springGentle()) + fadeIn(tween(200)),
            exit = shrinkVertically(tween(220, easing = EaseOutCubic)) + fadeOut(tween(140)),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Palette.Card)
                    .padding(horizontal = 4.dp),
            ) { HomeScoreContext(state, summary, onOpen) }
        }
    }
}

private val RoundedOutlook = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)

/** The contextual card for a [Notice]. [onAction] is only reachable for notices that carry a button. */
@Composable
fun DayNotice(notice: Notice, onAction: () -> Unit) {
    when (notice) {
        Notice.NeedsPermission -> NoticeCard(
            Glyph.Bluetooth, "Bluetooth access is off", "Circlet needs the Nearby devices permission to reach your strap.",
            action = "Allow access", onAction = onAction,
        )
        Notice.Unpaired -> NoticeCard(
            Glyph.Strap, "No strap paired", "Pair your strap and Circlet starts reading your heart rate straight away.",
            action = "Pair strap", onAction = onAction,
        )
        Notice.BluetoothOff -> NoticeCard(Glyph.Bluetooth, "Bluetooth is turned off", "Turn it on and your strap reconnects on its own.")
        Notice.Searching -> NoticeCard(
            Glyph.Search, "Looking for your strap",
            "Keep it within a few metres. It reconnects by itself, and nothing is lost while it is away.",
        ) { Sweep(Palette.Sleep) }
        is Notice.StrapTrouble -> NoticeCard(
            Glyph.Warning, "The strap needs attention", notice.error.words(),
            tint = Palette.Warn, action = "Open strap", onAction = onAction,
        )
        is Notice.CatchingUp -> NoticeCard(
            Glyph.Pulse, "Catching up on history",
            "${hoursMinutes(notice.minutes)} of heart rate pulled from the strap so far. Scores fill in as it arrives.",
        ) { Sweep(Palette.Strain) }
        Notice.FirstNight -> NoticeCard(
            Glyph.Moon, "Your first night is ahead",
            "Wear the strap to bed. Sleep appears tomorrow morning, and Strain builds through today.",
        )
        is Notice.Calibrating -> NoticeCard(
            Glyph.Pulse, "Learning your baseline",
            "${notice.nights} of $BASELINE_NIGHTS nights recorded, ${notice.left} to go. " +
                "Until then recovery is an early estimate against typical adult values.",
        )
        is Notice.Wellness -> NoticeCard(
            Glyph.Heart,
            when (notice.flag.kind) {
                WellnessKind.ILLNESS -> "Your body may be fighting something"
                WellnessKind.OVERREACHING -> "You may be overreaching"
            },
            notice.flag.detail.trimEnd('.') + "." +
                if (notice.flag.confidence == Confidence.HIGH) "" else " This is an early signal, not a diagnosis.",
            tint = Palette.Warn,
        )
        is Notice.EmptyDay -> if (notice.today) {
            NoticeCard(Glyph.Strap, "Nothing from today yet", "${notice.reason.words()}. Pull down to sync.")
        } else {
            NoticeCard(Glyph.Strap, "Nothing recorded this day", "${notice.reason.words()}.")
        }
    }
}

@Composable
private fun ActivitiesCard(
    summary: DaySummary?,
    loading: Boolean,
    onOpen: (DayScreen) -> Unit,
    onOpenActivity: (String) -> Unit,
    onOpenAllActivities: () -> Unit,
    onStartWorkout: (() -> Unit)?,
) {
    val format = LocalTimeFormat.current
    Card(
        "Today's activities",
        trailing = {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(Shapes.pill)
                    .pressable(pressedScale = 0.88f, role = Role.Button, onClickLabel = "All activities", onClick = onOpenAllActivities),
                contentAlignment = Alignment.Center,
            ) { Icon(Glyph.Expand, Palette.Dim, 18.dp) }
        },
    ) {
        if (loading) {
            repeat(2) { Skeleton(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(56.dp)) }
            return@Card
        }
        val sleep = summary?.sleep?.value
        if (sleep != null) {
            TileRow(sleep.timeAsleep.hoursMinutes(), Palette.Sleep, "Sleep", format.time(sleep.start) + "\n" + format.time(sleep.end), glyph = Glyph.Moon) { onOpen(DayScreen.SLEEP) }
        }
        summary?.naps?.forEach { nap ->
            TileRow(nap.timeAsleep.hoursMinutes(), Palette.Sleep, "Nap", format.time(nap.start) + "\n" + format.time(nap.end), glyph = Glyph.Moon) { onOpen(DayScreen.SLEEP) }
        }
        summary?.activities?.forEach { activity ->
            TileRow(
                activity.strain.value?.decimal(), Palette.Strain, activity.sport.label(),
                format.time(activity.start) + "\n" + format.time(activity.end), glyph = activity.sport.glyph(),
            ) { onOpenActivity(activity.id) }
        }
        if (sleep == null && summary?.naps.isNullOrEmpty() && summary?.activities.isNullOrEmpty()) {
            GhostRow(Glyph.Bolt, "Nothing yet", "Sleep and activities appear here as the strap records them")
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton("All activities", glyph = Glyph.Calendar, modifier = Modifier.weight(1f)) { onOpenAllActivities() }
            if (onStartWorkout != null) {
                SecondaryButton("Start activity", glyph = Glyph.Clock, modifier = Modifier.weight(1f)) { onStartWorkout() }
            }
        }
    }
}

/** Tonight's recommended bedtime and sleep need, with the way into the alarm. */
@Composable
private fun TonightCard(summary: DaySummary?, onOpenAlarms: () -> Unit) {
    val need = summary?.sleepNeed ?: return
    Card("Tonight's sleep", trailing = { Icon(Glyph.ChevronRight, Palette.White, 13.dp) }, onClick = onOpenAlarms) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TonightFigure(Glyph.Sunset, need.recommendedBedtime?.let { LocalTimeFormat.current.time(it) }, "Recommended\nbedtime", Modifier.weight(1f))
            Box(
                Modifier
                    .width(44.dp)
                    .height(1.5.dp)
                    .background(Palette.Ghost),
            )
            TonightFigure(Glyph.Moon, need.duration.value?.hoursMinutes(), "Sleep\nneeded", Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        SecondaryButton("Edit alarm", glyph = Glyph.Edit) { onOpenAlarms() }
    }
}

@Composable
private fun TonightFigure(glyph: Glyph, value: String?, caption: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(glyph, Palette.White, 22.dp)
            Spacer(Modifier.width(8.dp))
            if (value != null) Text(value, style = number(20.sp)) else AbsentDash()
        }
        Text(caption.uppercase(), style = caps(8.5.sp, Palette.Dim), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun JournalCard(onOpenJournal: () -> Unit, onOpenInsights: () -> Unit) {
    Card("My journal", trailing = { Icon(Glyph.ChevronRight, Palette.White, 13.dp) }, onClick = onOpenJournal) {
        Text("Log yesterday's behaviours and see which ones move your recovery.", style = body(13.sp))
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton("Journal", glyph = Glyph.Journal, modifier = Modifier.weight(1f)) { onOpenJournal() }
            SecondaryButton("Insights", glyph = Glyph.Bulb, modifier = Modifier.weight(1f)) { onOpenInsights() }
        }
    }
}

@Composable
private fun StressCard(summary: DaySummary?, onOpenStress: () -> Unit) {
    val timeline = summary?.stress?.timeline.orEmpty()
    val last = timeline.lastOrNull()
    Card("Stress monitor", trailing = { Icon(Glyph.ChevronRight, Palette.White, 13.dp) }, onClick = onOpenStress) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                last?.let { "Last updated ${LocalTimeFormat.current.time(it.at)}" } ?: "No stress readings yet",
                style = label(11.5.sp), modifier = Modifier.weight(1f),
            )
            if (last != null) {
                Text(stressWord(last.score).uppercase(), style = caps(11.sp, Palette.stress(last.score)))
                Spacer(Modifier.width(8.dp))
                Text(last.score.toInt().toString(), style = number(15.sp))
            }
        }
        Spacer(Modifier.height(10.dp))
        StressLine(timeline)
    }
}

@Composable
private fun HeartCard(state: DayUiState, summary: DaySummary?, loading: Boolean) {
    val strap = state.strap
    val connected = strap.link == LinkState.CONNECTED
    val live = strap.liveHeartRateBpm?.takeIf { it > 0 }
    val shown = if (state.isToday) live else summary?.heart?.averageBpm?.value
    Card(
        if (state.isToday) "Heart rate" else "Average heart rate",
        trailing = {
            if (state.isToday) {
                LiveDot(if (connected) Palette.Teal else Palette.Faint, connected && live != null)
                Text(
                    if (connected) "LIVE" else "OFFLINE",
                    style = caps(10.sp, if (connected) Palette.Teal else Palette.Faint),
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        },
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            when {
                loading -> Skeleton(Modifier.size(width = 56.dp, height = 24.dp))
                shown != null -> Text(shown.toString(), style = number(34.sp))
                else -> AbsentDash(Modifier.padding(vertical = 14.dp))
            }
            Text(" BPM", style = caps(10.sp, Palette.Dim), modifier = Modifier.padding(bottom = 6.dp))
        }
        Spacer(Modifier.height(8.dp))
        HeartRateChart(
            summary?.heartRateByMinute.orEmpty(),
            Palette.Strain,
            if (state.isToday) "Your day's heart rate draws here as the strap syncs" else "No heart rate was recorded on this day",
            loading = loading,
        )
    }
}

@Composable
private fun StrainRecoveryCard(state: DayUiState) {
    val week = state.week
    if (week.size < 2) return
    Card("Strain & recovery") {
        StrainRecoveryChart(
            week.map { it.strain.score.value },
            week.map { it.recovery.score.value },
            week.dayLabels(),
        )
    }
}

/** The workout being recorded, shown above everything else on Home. Tapping it opens the live page. */
@Composable
private fun LiveWorkoutCard(live: LiveWorkout, onOpen: () -> Unit) {
    var now by remember(live.startedAt) { mutableStateOf(kotlin.time.Clock.System.now()) }
    androidx.compose.runtime.LaunchedEffect(live.startedAt) {
        while (true) {
            now = kotlin.time.Clock.System.now()
            kotlinx.coroutines.delay(1_000)
        }
    }
    val seconds = live.activeDuration(now).inWholeSeconds
    Card(onClick = onOpen) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiveDot(color = if (live.paused) Palette.Warn else Palette.Teal, active = !live.paused)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${live.sport.label()} ${if (live.paused) "paused" else "live"}".uppercase(),
                        style = caps(10.5.sp, if (live.paused) Palette.Warn else Palette.Teal),
                    )
                }
                Text(
                    "%d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60),
                    style = number(30.sp),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(live.heartRateBpm?.toString() ?: "–", style = number(26.sp))
                Text("BPM", style = caps(9.sp, Palette.Dim))
            }
            Icon(Glyph.ChevronRight, Palette.Faint, 18.dp, Modifier.padding(start = 8.dp))
        }
    }
}

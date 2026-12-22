package app.circlet.ui.day

import app.circlet.core.HomeScore
import app.circlet.core.Recovery
import app.circlet.core.Steps
import app.circlet.core.Strain
import app.circlet.ui.plan.WeekZonesCard
import kotlinx.coroutines.flow.map
import app.circlet.ui.design.fullDay
import kotlinx.datetime.daysUntil
import app.circlet.ui.trends.spans
import app.circlet.ui.design.grouped
import app.circlet.ui.design.ShareSheet
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.IconButton
import app.circlet.ui.design.Figure
import app.circlet.ui.design.DaySheet
import app.circlet.core.UserSettings
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import app.circlet.ui.design.minuteLabel
import kotlinx.datetime.toLocalDateTime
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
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
    onOpenPlanner: () -> Unit = {},
    onOpenCoach: () -> Unit = {},
    settings: UserSettings? = null,
    onSettings: (UserSettings) -> Unit = {},
    moments: @Composable () -> Unit = {},
    travel: @Composable () -> Unit = {},
    plan: @Composable () -> Unit = {},
) {
    var picking by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var arranging by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    // A hidden score shows for the day it was tapped on, until Home is left.
    var revealed by remember(state.date) { mutableStateOf(emptySet<HomeScore>()) }
    val covered = settings?.hiddenScores.orEmpty() - revealed
    val openScore: (DayScreen) -> Unit = { screen ->
        val score = HomeScore.valueOf(screen.name)
        if (score in covered) revealed = revealed + score else onOpen(screen)
    }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val collapsed by remember { derivedStateOf { scroll.value > with(density) { 190.dp.toPx() } } }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        TopBar(state.date, state.today, state.strap, onShift, onProfile, onStrap, refreshing = refreshing, onSync = onRefresh, onPickDay = { picking = true })
        if (!state.isToday) BackToToday { onShift(state.date.daysUntil(state.today).toLong()) }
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
                Dials(summary, loading, covered, openScore)
                if (covered.isNotEmpty()) Text("Tap a covered score to see it", style = label(11.sp, Palette.Faint), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                MonitorTiles(state, summary, loading, onOpenMonitor, onOpenStress)
                if (live != null) LiveWorkoutCard(live, onOpenLive)
                when (val day = state.day) {
                    is Loadable.Failed -> ErrorState(day.message, onRetry)
                    else -> state.notice?.takeUnless { it is Notice.CatchingUp }?.let { DayNotice(it) { onNotice(it) } }
                }
                if (state.isToday) travel()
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
                if (summary != null && covered.isEmpty()) DailyOutlook(state, summary, onOpen, onOpenCoach)
                ActivitiesCard(
                    summary, loading, state.isToday, onOpen, onOpenActivity, onOpenAllActivities,
                    onStartWorkout = onStartWorkout.takeIf { state.isToday && live == null },
                )
                if (state.isToday) TonightCard(summary, onOpenPlanner, onOpenAlarms)
                moments()
                if (state.isToday) plan()
                JournalCard(onOpenJournal, onOpenInsights)
                SectionTitle(
                    "My Dashboard",
                    trailing = { IconButton(Glyph.Settings, "Choose what the dashboard shows", Palette.Dim) { arranging = true } },
                )
                Dashboard(state, summary, loading, onOpenMetric, settings)
                WeekZonesCard(state)
                HeartCard(state, summary, loading)
                if (HomeScore.STRAIN !in covered && HomeScore.RECOVERY !in covered) StrainRecoveryCard(state)
            }
        }
    }
    AnimatedVisibility(
        collapsed,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { -it / 2 },
        exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { -it / 2 },
    ) {
        MiniDials(state.day.valueOrNull, covered, openScore)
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
            if (state.day.valueOrNull != null) {
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Share this day", glyph = Glyph.Share) { adding = false; sharing = true }
            }
        }
    }
    if (picking) {
        DaySheet("Go to a day", state.date, state.today, onDismiss = { picking = false }) {
            onShift(state.date.daysUntil(it).toLong())
            picking = false
        }
    }
    val shared = state.day.valueOrNull
    if (sharing && shared != null) ShareDay(shared, state.date.fullDay()) { sharing = false }
    if (arranging && settings != null) {
        DashboardSheet(settings.dashboard, onDismiss = { arranging = false }) { onSettings(settings.copy(dashboard = it)) }
    }
}

@Composable
private fun BackToToday(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .pressable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Back to today", style = label(13.sp, Palette.Teal))
        Icon(Glyph.ChevronRight, Palette.Teal, 12.dp, Modifier.padding(start = 4.dp))
    }
}

/** The three scores and what fed them, as a picture. */
@Composable
private fun ShareDay(day: DaySummary, name: String, onDismiss: () -> Unit) {
    ShareSheet("My day", name, "circlet-${day.date}.png", onDismiss) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Figure(day.sleepPerformance.percent.value?.let { "$it%" }, "Sleep", Palette.Sleep)
            Figure(day.recovery.score.value?.let { "$it%" }, "Recovery", Palette.recovery(day.recovery.score.value))
            Figure(day.strain.score.value?.decimal(), "Strain", Palette.Strain, alignEnd = true)
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Figure(day.sleep.value?.timeAsleep?.hoursMinutes(), "Asleep")
            Figure(day.heart.hrv.rmssdMs.value?.decimal(0), "HRV")
            Figure(day.steps.count.value?.grouped(), "Steps", alignEnd = true)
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
private fun Dials(summary: DaySummary?, loading: Boolean, covered: Set<HomeScore>, onOpen: (DayScreen) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        val sleep = summary?.sleepPerformance?.percent?.takeUnless { HomeScore.SLEEP in covered }
        MetricDial(
            "Sleep", Glyph.Moon, Palette.Sleep, sleep?.value?.toString(), "%", sleep?.value?.div(100f),
            loading, delayMs = 0,
        ) { onOpen(DayScreen.SLEEP) }
        val recovery = summary?.recovery?.score?.takeUnless { HomeScore.RECOVERY in covered }
        MetricDial(
            "Recovery", Glyph.Pulse, Palette.recovery(recovery?.value), recovery?.value?.toString(), "%", recovery?.value?.div(100f),
            loading, delayMs = 80,
        ) { onOpen(DayScreen.RECOVERY) }
        val strain = summary?.strain?.score?.takeUnless { HomeScore.STRAIN in covered }
        val target = summary?.targetStrain?.score?.value?.takeUnless { HomeScore.STRAIN in covered }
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
private fun MiniDials(summary: DaySummary?, covered: Set<HomeScore>, onOpen: (DayScreen) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(Palette.BgTop)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val sleep = summary?.sleepPerformance?.percent?.value.takeUnless { HomeScore.SLEEP in covered }
        val recovery = summary?.recovery?.score?.value.takeUnless { HomeScore.RECOVERY in covered }
        val strain = summary?.strain?.score?.value.takeUnless { HomeScore.STRAIN in covered }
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
private fun MonitorTiles(state: DayUiState, summary: DaySummary?, loading: Boolean, onOpenMonitor: () -> Unit, onOpenStress: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val vitals = summary?.let(::vitals)
        val measured = vitals?.count { it.value != null } ?: 0
        val inRange = vitals?.count { it.inRange == true } ?: 0
        MonitorTile(
            "Health monitor", Modifier.weight(1f), onOpenMonitor,
            badge = { Icon(if (measured > 0 && inRange == measured) Glyph.Check else Glyph.Info, Palette.Teal, 13.dp) },
            badgeTint = Palette.Teal,
            headline = when {
                loading -> "Loading"
                measured == 0 -> "No data"
                inRange == measured -> "Within range"
                else -> "Outside range"
            },
            headlineColor = if (measured > 0 && inRange < measured) Palette.Warn else if (measured == 0) Palette.Faint else Palette.Teal,
            detail = if (loading) "" else if (measured == 0) "Wear it overnight" else "$inRange of $measured metrics",
        )
        val stress = summary?.stress?.timeline?.lastOrNull()
        val color = stress?.let { Palette.stress(it.score) } ?: Palette.Faint
        val format = LocalTimeFormat.current
        MonitorTile(
            "Stress monitor", Modifier.weight(1f), onOpenStress,
            badge = { Text(stress?.score?.let(::stressOnThree) ?: "–", style = number(10.sp, color)) },
            badgeTint = color,
            headline = stress?.let { stressWord(it.score) } ?: if (loading) "Loading" else "No data",
            headlineColor = color,
            detail = stress?.let { format.time(it.at) } ?: if (loading) "" else if (state.isToday) "Updates as you wear it" else "Nothing recorded",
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
            .background(Palette.CardFill)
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

/** The one thing worth knowing before opening the outlook: what the recovery asks of the day. */
internal fun outlookLine(day: DaySummary): String? {
    val score = day.recovery.score.value ?: return null
    val target = day.targetStrain.score.value
    val strain = day.strain.score.value ?: 0.0
    return when {
        target == null -> "Recovery is $score%."
        strain >= target -> "Recovery is $score%. You have reached today's strain target of ${target.decimal()}."
        score >= 67 -> "Recovery is $score%. A good day to push: aim for ${target.decimal()} strain."
        score >= 34 -> "Recovery is $score%. Keep it moderate: aim for ${target.decimal()} strain."
        else -> "Recovery is $score%. Take it easy and stay near ${target.decimal()} strain."
    }
}

/** The gradient pill under My Day. It opens to say what today's numbers mean together. */
@Composable
private fun DailyOutlook(state: DayUiState, summary: DaySummary, onOpen: (DayScreen) -> Unit, onOpenCoach: () -> Unit) {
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
            .background(Palette.Outlook)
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
            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                Text(if (state.isToday) "Your daily outlook" else "Outlook for the day", style = title(14.5.sp))
                (if (state.isToday) outlookLine(summary) else summary.recovery.score.value?.let { "Recovery was $it%" + summary.strain.score.value?.let { strain -> ", strain ${strain.decimal()}." }.orEmpty() })?.let { Text(it, style = label(12.5.sp, Palette.White), modifier = Modifier.padding(top = 3.dp)) }
            }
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
            ) {
                HomeScoreContext(state, summary, onOpen)
                if (state.isToday) ListRow("Ask about your data", Glyph.Bulb, "Why your recovery moved, how hard to train, and more", onClick = onOpenCoach)
            }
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
    isToday: Boolean,
    onOpen: (DayScreen) -> Unit,
    onOpenActivity: (String) -> Unit,
    onOpenAllActivities: () -> Unit,
    onStartWorkout: (() -> Unit)?,
) {
    val format = LocalTimeFormat.current
    Card(
        if (isToday) "Today's activities" else "Activities",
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
private fun TonightCard(summary: DaySummary?, onOpenPlanner: () -> Unit, onOpenAlarms: () -> Unit) {
    val need = summary?.sleepNeed ?: return
    Card("Tonight's sleep", trailing = { Icon(Glyph.ChevronRight, Palette.White, 13.dp) }, onClick = onOpenPlanner) {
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
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton("Plan", glyph = Glyph.Moon, modifier = Modifier.weight(1f)) { onOpenPlanner() }
            SecondaryButton("Alarms", glyph = Glyph.Alarm, modifier = Modifier.weight(1f)) { onOpenAlarms() }
        }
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
        Text("Log what shaped your day and see which habits move your recovery.", style = body(13.sp))
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton("Journal", glyph = Glyph.Journal, modifier = Modifier.weight(1f)) { onOpenJournal() }
            SecondaryButton("Insights", glyph = Glyph.Bulb, modifier = Modifier.weight(1f)) { onOpenInsights() }
        }
    }
}

/** The synced day with live minutes filling its gaps. The newest live minute is still being measured, so it waits. */
internal fun withLiveMinutes(synced: List<Int?>, live: Map<Int, Int>): List<Int?> {
    val measuring = live.keys.maxOrNull() ?: return synced
    return List(maxOf(synced.size, 1440)) { minute -> synced.getOrNull(minute) ?: live[minute].takeIf { minute != measuring } }
}

@Composable
private fun HeartCard(state: DayUiState, summary: DaySummary?, loading: Boolean) {
    val strap = state.strap
    val connected = strap.link == LinkState.CONNECTED
    val live = strap.liveHeartRateBpm?.takeIf { it > 0 }
    val format = LocalTimeFormat.current
    // Live readings since the last sync, by minute of the day, so the line reaches now before the history lands.
    val liveMinutes = remember(state.date) { mutableStateMapOf<Int, Int>() }
    LaunchedEffect(live, state.isToday) {
        if (live == null || !state.isToday) return@LaunchedEffect
        val clock = kotlin.time.Clock.System.now().toLocalDateTime(format.zone)
        liveMinutes[clock.hour * 60 + clock.minute] = live
    }
    val synced = summary?.heartRateByMinute.orEmpty()
    // Read again only when a minute starts, not on every beat, so the chart is not redrawn each second.
    val minutes = remember(synced, liveMinutes.size) { withLiveMinutes(synced, liveMinutes) }
    val lastSynced = synced.indexOfLast { it != null }.takeIf { it >= 0 }
    val shown = if (state.isToday) live ?: lastSynced?.let { synced[it] } else summary?.heart?.averageBpm?.value
    Card(
        if (state.isToday) "Heart rate" else "Average heart rate",
        trailing = {
            if (state.isToday) {
                // LIVE only while a reading is actually arriving; the strap holds the stream during a sync.
                val streaming = connected && live != null
                val status = when {
                    streaming -> "LIVE"
                    !connected -> "OFFLINE"
                    strap.onWrist == false -> "OFF WRIST"
                    strap.sync.draining -> "SYNCING"
                    else -> "CONNECTING"
                }
                LiveDot(if (streaming) Palette.Teal else Palette.Faint, streaming)
                Text(
                    status,
                    style = caps(10.sp, if (streaming) Palette.Teal else Palette.Faint),
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        },
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            when {
                loading -> Skeleton(Modifier.size(width = 56.dp, height = 24.dp))
                shown != null -> Text(shown.toString(), style = number(34.sp, if (state.isToday && live == null) Palette.Dim else Palette.White))
                else -> AbsentDash(Modifier.padding(vertical = 14.dp))
            }
            Text(" BPM", style = caps(10.sp, Palette.Dim), modifier = Modifier.padding(bottom = 6.dp))
            if (state.isToday && live == null && lastSynced != null) {
                Text(
                    "  last synced ${minuteLabel(lastSynced, format.twentyFourHour)}",
                    style = label(11.sp, Palette.Faint),
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        key(state.date) {
            HeartRateChart(
                minutes,
                Palette.Strain,
                if (state.isToday) "Your day's heart rate draws here as the strap syncs" else "No heart rate was recorded on this day",
                loading = loading,
                spans = summary?.spans(LocalTimeFormat.current.zone).orEmpty(),
            )
        }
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

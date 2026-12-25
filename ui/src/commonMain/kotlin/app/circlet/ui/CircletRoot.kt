package app.circlet.ui

import app.circlet.ui.day.TravelCard
import app.circlet.ui.design.ErrorState
import app.circlet.ui.more.BreatheMode
import app.circlet.ui.more.DetectionScreen
import app.circlet.ui.plan.PlanCard
import app.circlet.ui.plan.PlanScreen
import app.circlet.ui.portability.CloudSetupScreen
import app.circlet.ui.trends.MonthReportScreen
import app.circlet.ui.trends.StreaksScreen
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import app.circlet.ui.health.HeartDayScreen
import app.circlet.core.showsCycle
import app.circlet.ui.health.CycleScreen
import app.circlet.ui.journal.MorningJournal
import app.circlet.ui.more.MoreFacts
import app.circlet.ui.day.MomentsCard
import app.circlet.ui.coach.CoachScreen
import app.circlet.ui.health.HealthspanScreen
import app.circlet.ui.health.HealthspanViewModel
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import app.circlet.ui.health.HealthMonitorScreen
import app.circlet.ui.health.HealthScreen
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.savedstate.read
import app.circlet.AppContainer
import app.circlet.core.ClockStyle
import app.circlet.core.LinkState
import app.circlet.core.MetricKind
import app.circlet.ui.alarm.AlarmsScreen
import app.circlet.ui.alarm.SleepPlannerScreen
import app.circlet.ui.day.DayScreen
import app.circlet.ui.day.HomeScreen
import app.circlet.ui.day.RecoveryScreen
import app.circlet.ui.day.SleepScreen
import app.circlet.ui.day.StrainScreen
import app.circlet.ui.design.CircletTheme
import app.circlet.ui.design.EaseOutCubic
import app.circlet.ui.design.EaseOutExpo
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.MessageBar
import app.circlet.ui.design.Palette
import app.circlet.ui.design.TimeFormat
import app.circlet.ui.design.label
import app.circlet.ui.design.pressable
import app.circlet.ui.design.springBouncy
import app.circlet.ui.design.springGentle
import app.circlet.ui.design.springSnappy
import app.circlet.ui.more.AboutScreen
import app.circlet.ui.more.DiagnosticsScreen
import app.circlet.ui.more.MoreActions
import app.circlet.ui.more.NotificationsScreen
import app.circlet.ui.more.DeviceSettingsScreen
import app.circlet.ui.more.MoreScreen
import app.circlet.ui.more.PairScreen
import app.circlet.ui.more.ProfileScreen
import app.circlet.ui.more.UnitsScreen
import app.circlet.ui.more.ZonesScreen
import app.circlet.ui.more.rememberNotice
import app.circlet.ui.journal.JournalInsightsScreen
import app.circlet.ui.journal.JournalScreen
import app.circlet.ui.onboarding.OnboardingFlow
import app.circlet.ui.more.BreatheScreen
import app.circlet.ui.stress.StressScreen
import app.circlet.ui.trends.MetricTrendScreen
import app.circlet.ui.trends.RecordsScreen
import app.circlet.ui.trends.ThroughTheDayCard
import app.circlet.ui.trends.TrendsScreen
import app.circlet.ui.trends.WeeklyRecapScreen
import app.circlet.ui.workout.ActivityDetailScreen
import app.circlet.ui.workout.LiveWorkoutScreen
import app.circlet.ui.workout.StartWorkoutScreen
import app.circlet.ui.workout.WorkoutsScreen
import app.circlet.ui.state.DayViewModel
import app.circlet.ui.state.MoreViewModel
import app.circlet.ui.state.Notice
import app.circlet.ui.state.PairingViewModel
import app.circlet.ui.state.containerViewModel
import app.circlet.ui.strap.PairingFix
import app.circlet.ui.strap.rememberAccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil

/** The four destinations on the floating bar. Sleep, Recovery and Strain open from Home's dials. */
enum class Tab(val route: String, val title: String, val glyph: Glyph) {
    HOME("home", "Home", Glyph.Home),
    HEALTH("health", "Health", Glyph.Heart),
    TRENDS("trends", "Trends", Glyph.Trends),
    MORE("more", "More", Glyph.Menu),
}

/**
 * Screens pushed on top of a tab.
 *
 * Route table:
 * - sleep, recovery, strain: the three detail screens behind Home's dials
 * - health/monitor: HealthMonitorScreen
 * - more/profile, more/units, more/about, more/updates, more/pair, more/data, more/import, more/zones, more/diagnostics,
 *   more/notifications, more/breathe: More rows and setup screens
 * - trends/metric/{kind}/{date}: MetricTrendScreen. trends/recap: WeeklyRecapScreen. trends/records: RecordsScreen
 * - health/heart: HeartDayScreen. health/cycle: CycleScreen. coach: CoachScreen
 * - alarms: AlarmsScreen. planner: SleepPlannerScreen
 * - stress/{date}: StressScreen
 * - journal/{date}: JournalScreen. insights/journal: JournalInsightsScreen
 * - workouts: WorkoutsScreen. workout/{id}/{date}: ActivityDetailScreen
 * - workout/start: StartWorkoutScreen. workout/live: LiveWorkoutScreen
 * - debug/gallery: debug builds only
 */
object Routes {
    const val ONBOARDING = "onboarding"
    const val SLEEP = "sleep"
    const val RECOVERY = "recovery"
    const val STRAIN = "strain"
    const val HEALTH_MONITOR = "health/monitor"
    const val HEALTHSPAN = "health/healthspan"
    const val PROFILE = "more/profile"
    const val DEVICE = "more/device"
    const val UNITS = "more/units"
    const val ABOUT = "more/about"
    const val PAIR = "more/pair"
    const val DATA = "more/data"
    const val IMPORT = "more/import"
    const val BREATHE = "more/breathe"
    const val NOTIFICATIONS = "more/notifications"
    const val DETECTION = "more/detection"
    const val PLAN = "plan"
    const val MONTH = "trends/month"
    const val STREAKS = "trends/streaks"
    const val ZONES = "more/zones"
    const val DIAGNOSTICS = "more/diagnostics"
    const val UPDATES = "more/updates"
    const val RECAP = "trends/recap"
    const val RECORDS = "trends/records"
    const val ALARMS = "alarms"
    const val PLANNER = "planner"
    const val COACH = "coach"
    const val CYCLE = "health/cycle"
    const val HEART = "health/heart"
    const val JOURNAL_INSIGHTS = "insights/journal"
    const val START_WORKOUT = "workout/start"
    const val LIVE_WORKOUT = "workout/live"
    const val GALLERY = "debug/gallery"

    fun trend(kind: MetricKind, date: LocalDate) = "trends/metric/${kind.name}/$date"
    fun stress(date: LocalDate) = "stress/$date"

    fun breathe(mode: BreatheMode) = "breathe/${mode.name}"
    fun journal(date: LocalDate) = "journal/$date"
    const val WORKOUTS = "workouts"
    fun workout(id: String, date: LocalDate) = "workout/$id/$date"
}

private fun stringArg(name: String) = navArgument(name) { type = NavType.StringType }

private fun NavBackStackEntry.arg(name: String): String = arguments?.read { getStringOrNull(name) }.orEmpty()

private fun NavBackStackEntry.date(name: String): LocalDate = LocalDate.parse(arg(name))

/** Shows one short line above the navigation bar. Screens reach it through [LocalMessenger]. */
class Messenger {
    var text by mutableStateOf<String?>(null)
        private set
    var shown by mutableIntStateOf(0)
        private set

    /** The button beside the line, such as Undo, or null. */
    var action by mutableStateOf<String?>(null)
        private set
    private var onAction: () -> Unit = {}

    fun show(message: String) = offer(message, null) {}

    /** Shows [message] with a button. The line stays longer, so there is time to reach it. */
    fun offer(message: String, action: String?, onAction: () -> Unit) {
        text = message
        this.action = action
        this.onAction = onAction
        shown++
    }

    fun act() {
        val run = onAction
        clear()
        run()
    }

    fun clear() {
        text = null
        onAction = {}
    }
}

val LocalMessenger = staticCompositionLocalOf { Messenger() }

@Composable
fun CircletRoot(host: CircletHost) {
    val cloud = remember { host.cloud }
    val cloudState by cloud.state.collectAsStateWithLifecycle()
    val system24 = systemUses24HourClock()
    // Offered once at start; the app works without it, and More › Data can connect later.
    var cloudPromptDismissed by remember { mutableStateOf(host.cloudPromptDismissed()) }
    if (cloudState.supported && !cloudState.signedIn && !cloudPromptDismissed) {
        CircletTheme(TimeFormat(TimeZone.currentSystemDefault(), system24)) {
            app.circlet.ui.portability.CloudSetupScreen(cloud) {
                host.dismissCloudPrompt()
                cloudPromptDismissed = true
            }
        }
        return
    }
    var attempt by remember { mutableIntStateOf(0) }
    var opened by remember { mutableStateOf<Result<AppContainer>?>(null) }
    LaunchedEffect(attempt) {
        opened = null
        opened = withContext(Dispatchers.IO) {
            try {
                Result.success(host.openContainer())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failed: Exception) {
                Result.failure(failed)
            }
        }
    }
    val container = opened?.getOrNull()
    if (container == null) {
        CircletTheme(TimeFormat(TimeZone.currentSystemDefault(), system24)) {
            Box(Modifier.fillMaxSize().background(Palette.Background).padding(24.dp), contentAlignment = Alignment.Center) {
                if (opened == null) Text("Loading your cloud history…", color = Palette.Dim)
                else app.circlet.ui.design.ErrorState("Your data could not be opened. Check your cloud connection and try again. Unsent changes have not been cleared.") { attempt++ }
            }
        }
        return
    }
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val timeFormat = remember(settings.clock) {
        TimeFormat(
            container.time.zone(),
            when (settings.clock) {
                ClockStyle.MATCH_SYSTEM -> system24
                ClockStyle.H12 -> false
                ClockStyle.H24 -> true
            },
        )
    }
    val messenger = remember { Messenger() }
    CircletTheme(timeFormat, settings.theme) {
        CompositionLocalProvider(LocalMessenger provides messenger, LocalHost provides host, LocalAppContainer provides container) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Palette.Background),
            ) { Shell(container, messenger, host) }
        }
    }
}

private fun NavHostController.select(tab: Tab) {
    navigate(tab.route) {
        popUpTo(Tab.HOME.route) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun Shell(container: AppContainer, messenger: Messenger, host: CircletHost) {
    val liveWorkout by container.workouts.live.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    val start = remember { if (container.onboarding.completed.value) Tab.HOME.route else Routes.ONBOARDING }
    val entry by nav.currentBackStackEntryAsState()
    val tab = Tab.entries.find { it.route == entry?.destination?.route }
    val access = rememberAccess()
    val openBluetoothSettings = rememberOpenBluetoothSettings()

    // Scoped to the activity so Home and the three detail tabs share one selected date.
    val day = containerViewModel { c, saved -> DayViewModel(c.metrics, c.strap, c.time, saved) }
    val state by day.state.collectAsStateWithLifecycle()
    val refreshing by day.refreshing.collectAsStateWithLifecycle()
    val ownProfile by container.profile.profile.collectAsStateWithLifecycle()
    val ownSettings by container.settings.settings.collectAsStateWithLifecycle()
    val openCycle: (() -> Unit)? = if (ownSettings.showsCycle(ownProfile.sex)) ({ nav.navigate(Routes.CYCLE) }) else null
    LaunchedEffect(day) { day.messages.collect(messenger::show) }
    val inApp = entry != null && entry?.destination?.route != Routes.ONBOARDING
    LifecycleStartEffect(inApp) {
        if (inApp) day.setLive(true)
        onStopOrDispose { if (inApp) day.setLive(false) }
    }
    LaunchedEffect(messenger.shown) {
        if (messenger.text != null) {
            delay(if (messenger.action == null) 3_500 else 7_000)
            messenger.clear()
        }
    }
    val fixPairing: (PairingFix) -> Unit = { fix ->
        when (fix) {
            PairingFix.ALLOW_NEARBY -> access.requestNearby()
            PairingFix.BLUETOOTH_SETTINGS -> openBluetoothSettings()
        }
    }

    val openWorkout = { nav.navigate(if (liveWorkout != null) Routes.LIVE_WORKOUT else Routes.START_WORKOUT) }
    val request by host.openRequests.collectAsStateWithLifecycle()
    LaunchedEffect(request, inApp) {
        val wanted = request ?: return@LaunchedEffect
        // Before onboarding is done there is nothing to open; the request waits for it.
        if (!inApp) return@LaunchedEffect
        host.openRequests.value = null
        nav.select(Tab.HOME)
        when (wanted) {
            OpenRequest.HOME -> Unit
            OpenRequest.START_ACTIVITY -> openWorkout()
            OpenRequest.JOURNAL -> nav.navigate(Routes.journal(state.today))
            OpenRequest.PLANNER -> nav.navigate(Routes.PLANNER)
            OpenRequest.RECAP -> nav.navigate(Routes.RECAP)
            OpenRequest.STEPS -> nav.navigate(Routes.trend(MetricKind.STEPS, state.today))
            OpenRequest.STRAIN -> nav.navigate(Routes.STRAIN)
        }
    }
    var lastTab by remember { mutableStateOf(Tab.HOME) }
    if (tab != null) lastTab = tab
    var lastMessage by remember { mutableStateOf("") }
    messenger.text?.let { lastMessage = it }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBottomInset provides if (tab != null) FloatingBarHeight else 0.dp) {
            NavHost(
                nav,
                startDestination = start,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .then(if (tab == null) Modifier.navigationBarsPadding() else Modifier),
                enterTransition = {
                    val toRoute = targetState.destination.route
                    val fromRoute = initialState.destination.route
                    when {
                        toRoute in TabRoutes && fromRoute in TabRoutes ->
                            fadeIn(tween(180, easing = EaseOutCubic)) + scaleIn(tween(210, easing = EaseOutCubic), initialScale = 0.985f)
                        toRoute in ModalRoutes ->
                            slideInVertically(tween(280, easing = EaseOutExpo)) { it / 5 } + fadeIn(tween(180))
                        else ->
                            slideInHorizontally(tween(280, easing = EaseOutExpo)) { it / 4 } + fadeIn(tween(190))
                    }
                },
                exitTransition = {
                    val toRoute = targetState.destination.route
                    val fromRoute = initialState.destination.route
                    when {
                        toRoute in TabRoutes && fromRoute in TabRoutes ->
                            fadeOut(tween(130))
                        toRoute in ModalRoutes ->
                            fadeOut(tween(160))
                        else ->
                            slideOutHorizontally(tween(240, easing = EaseOutCubic)) { -it / 12 } + fadeOut(tween(180))
                    }
                },
                popEnterTransition = {
                    val fromRoute = initialState.destination.route
                    if (fromRoute in ModalRoutes) {
                        fadeIn(tween(180))
                    } else {
                        slideInHorizontally(tween(260, easing = EaseOutExpo)) { -it / 12 } + fadeIn(tween(180))
                    }
                },
                popExitTransition = {
                    val fromRoute = initialState.destination.route
                    if (fromRoute in ModalRoutes) {
                        slideOutVertically(tween(220, easing = EaseOutCubic)) { it / 5 } + fadeOut(tween(160))
                    } else {
                        slideOutHorizontally(tween(240, easing = EaseOutCubic)) { it / 4 } + fadeOut(tween(160))
                    }
                },
            ) {
                composable(Routes.ONBOARDING) {
                    OnboardingFlow {
                        nav.navigate(Tab.HOME.route) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                    }
                }
                composable(Tab.HOME.route) {
                    val home = moreViewModel(messenger)
                    val preferences by home.settings.collectAsStateWithLifecycle()
                    HomeScreen(
                        state, refreshing,
                        onRefresh = day::sync,
                        onShift = day::shift,
                        onOpen = { screen ->
                            nav.navigate(
                                when (screen) {
                                    DayScreen.SLEEP -> Routes.SLEEP
                                    DayScreen.RECOVERY -> Routes.RECOVERY
                                    DayScreen.STRAIN -> Routes.STRAIN
                                },
                            )
                        },
                        onNotice = { notice ->
                            when (notice) {
                                Notice.NeedsPermission -> access.requestNearby()
                                Notice.Unpaired -> nav.navigate(Routes.PAIR)
                                else -> nav.select(Tab.MORE)
                            }
                        },
                        onRetry = day::retry,
                        onProfile = { nav.navigate(Routes.PROFILE) },
                        onStrap = { nav.navigate(Routes.DEVICE) },
                        onOpenActivity = { id -> nav.navigate(Routes.workout(id, state.date)) },
                        onOpenAllActivities = { nav.navigate(Routes.WORKOUTS) },
                        live = liveWorkout,
                        onStartWorkout = { nav.navigate(Routes.START_WORKOUT) },
                        onOpenLive = { nav.navigate(Routes.LIVE_WORKOUT) },
                        onOpenMetric = { kind -> nav.navigate(Routes.trend(kind, state.date)) },
                        onOpenStress = { nav.navigate(Routes.stress(state.date)) },
                        onOpenMonitor = { nav.navigate(Routes.HEALTH_MONITOR) },
                        onOpenJournal = { nav.navigate(Routes.journal(state.date)) },
                        onOpenInsights = { nav.navigate(Routes.JOURNAL_INSIGHTS) },
                        onOpenAlarms = { nav.navigate(Routes.ALARMS) },
                        onOpenPlanner = { nav.navigate(Routes.PLANNER) },
                        onOpenCoach = { nav.navigate(Routes.COACH) },
                        settings = preferences,
                        onSettings = home::update,
                        name = ownProfile.name,
                        moments = { MomentsCard(state.date) },
                        travel = { TravelCard() },
                        plan = { PlanCard { nav.navigate(Routes.PLAN) } },
                    )
                }
                composable(Tab.HEALTH.route) {
                    val healthspan = containerViewModel { c, _ -> HealthspanViewModel(c.metrics) }
                    HealthScreen(
                        state,
                        onOpenMonitor = { nav.navigate(Routes.HEALTH_MONITOR) },
                        onOpenStress = { nav.navigate(Routes.stress(state.date)) },
                        onOpenRecords = { nav.navigate(Routes.RECORDS) },
                        onOpenRecap = { nav.navigate(Routes.RECAP) },
                        onOpenBreathe = { nav.navigate(Routes.BREATHE) },
                        onOpenMetric = { kind -> nav.navigate(Routes.trend(kind, state.date)) },
                        healthspan = healthspan.state.collectAsStateWithLifecycle().value,
                        onOpenHealthspan = { nav.navigate(Routes.HEALTHSPAN) },
                        onOpenProfile = { nav.navigate(Routes.PROFILE) },
                        onShift = day::shift,
                        onOpenHeart = { nav.navigate(Routes.HEART) },
                        onOpenCoach = { nav.navigate(Routes.COACH) },
                        onOpenCycle = openCycle,
                    )
                }
                composable(Routes.HEART) {
                    HeartDayScreen(state, onBack = { nav.popBackStack() }, onShift = day::shift, onOpenMetric = { kind -> nav.navigate(Routes.trend(kind, state.date)) })
                }
                composable(Routes.CYCLE) { CycleScreen { nav.popBackStack() } }
                composable(Routes.COACH) { CoachScreen { nav.popBackStack() } }
                composable(Routes.HEALTHSPAN) {
                    val healthspan = containerViewModel { c, _ -> HealthspanViewModel(c.metrics) }
                    HealthspanScreen(
                        healthspan.state.collectAsStateWithLifecycle().value,
                        onBack = { nav.popBackStack() },
                        onOpenProfile = { nav.navigate(Routes.PROFILE) },
                    )
                }
                composable(Routes.HEALTH_MONITOR) {
                    HealthMonitorScreen(state, onBack = { nav.popBackStack() }, onShift = day::shift, onOpenMetric = { kind -> nav.navigate(Routes.trend(kind, state.date)) })
                }
                composable(Routes.SLEEP) { SleepScreen(state, onBack = { nav.popBackStack() }, onRetry = day::retry, onShift = day::shift, onOpenPlanner = { nav.navigate(Routes.PLANNER) }) }
                composable(Routes.RECOVERY) { RecoveryScreen(state, onBack = { nav.popBackStack() }, onRetry = day::retry, onShift = day::shift) }
                composable(Routes.STRAIN) {
                    StrainScreen(
                        state,
                        onBack = { nav.popBackStack() },
                        onRetry = day::retry,
                        onShift = day::shift,
                        onOpenActivity = { id -> nav.navigate(Routes.workout(id, state.date)) },
                        throughDay = { ThroughTheDayCard(state.date) },
                    )
                }
                composable(Tab.MORE.route) {
                    val more = moreViewModel(messenger)
                    val strap by more.strapState.collectAsStateWithLifecycle()
                    val settings by more.settings.collectAsStateWithLifecycle()
                    val checks by more.checks.collectAsStateWithLifecycle()
                    val busy by more.busy.collectAsStateWithLifecycle()
                    val profile by more.profile.collectAsStateWithLifecycle()
                    val nextAlarm by container.alarms.next.collectAsStateWithLifecycle()
                    val cloud by container.cloud.state.collectAsStateWithLifecycle()
                    MoreScreen(
                        strap, settings, access, busy,
                        MoreActions(
                            sync = more::sync,
                            buzz = more::buzz,
                            find = more::find,
                            rename = more::rename,
                            forget = more::forget,
                            setBroadcast = more::setBroadcast,
                            setDoubleTap = { more.update(settings.copy(doubleTap = it)) },
                            setFindPhone = { more.update(settings.copy(findPhone = it)) },
                            pair = { nav.navigate(Routes.PAIR) },
                            profile = { nav.navigate(Routes.PROFILE) },
                            units = { nav.navigate(Routes.UNITS) },
                            notifications = { nav.navigate(Routes.NOTIFICATIONS) },
                            about = { nav.navigate(Routes.ABOUT) },
                            trends = { nav.select(Tab.TRENDS) },
                            journal = { nav.navigate(Routes.journal(state.date)) },
                            alarms = { nav.navigate(Routes.ALARMS) },
                            stress = { nav.navigate(Routes.stress(state.date)) },
                            workouts = { nav.navigate(Routes.WORKOUTS) },
                            data = { nav.navigate(Routes.DATA) },
                            importHistory = { nav.navigate(Routes.IMPORT) },
                            breathe = { nav.navigate(Routes.BREATHE) },
                            diagnostics = { nav.navigate(Routes.DIAGNOSTICS) },
                            gallery =host.gallery?.let { { nav.navigate(Routes.GALLERY) } },
                            device = { nav.navigate(Routes.DEVICE) },
                            updates = { nav.navigate(Routes.UPDATES) },
                            planner = { nav.navigate(Routes.PLANNER) },
                            coach = { nav.navigate(Routes.COACH) },
                            cycle = openCycle,
                            zones = { nav.navigate(Routes.ZONES) },
                            plan = { nav.navigate(Routes.PLAN) },
                            detection = { nav.navigate(Routes.DETECTION) },
                        ),
                        facts = MoreFacts(profile, nextAlarm, cloud),
                        updateLine = host.updateLine(),
                    )
                }
                composable(Routes.DEVICE) {
                    val more = moreViewModel(messenger)
                    val strap by more.strapState.collectAsStateWithLifecycle()
                    val settings by more.settings.collectAsStateWithLifecycle()
                    val checks by more.checks.collectAsStateWithLifecycle()
                    val busy by more.busy.collectAsStateWithLifecycle()
                    DeviceSettingsScreen(
                        strap, settings, checks, access, busy,
                        MoreActions(
                            sync = more::sync,
                            buzz = more::buzz,
                            find = more::find,
                            rename = more::rename,
                            forget = more::forget,
                            setBroadcast = more::setBroadcast,
                            setDoubleTap = { more.update(settings.copy(doubleTap = it)) },
                            setFindPhone = { more.update(settings.copy(findPhone = it)) },
                            pair = { nav.navigate(Routes.PAIR) },
                        ),
                        onBack = { nav.popBackStack() },
                    )
                }
                composable(Routes.PROFILE) {
                    val more = moreViewModel(messenger)
                    val profile by more.profile.collectAsStateWithLifecycle()
                    val settings by more.settings.collectAsStateWithLifecycle()
                    val error by more.profileError.collectAsStateWithLifecycle()
                    ProfileScreen(
                        profile, settings, error, more::saveProfile, more::update,
                        onZones = { nav.navigate(Routes.ZONES) },
                        onHealthspan = { nav.navigate(Routes.HEALTHSPAN) },
                        onUnits = { nav.navigate(Routes.UNITS) },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable(Routes.UNITS) {
                    val more = moreViewModel(messenger)
                    val settings by more.settings.collectAsStateWithLifecycle()
                    UnitsScreen(settings, more::update) { nav.popBackStack() }
                }
                composable(Routes.DETECTION) {
                    val more = moreViewModel(messenger)
                    val settings by more.settings.collectAsStateWithLifecycle()
                    DetectionScreen(settings, more::update) { nav.popBackStack() }
                }
                composable(Routes.PLAN) { PlanScreen { nav.popBackStack() } }
                composable(Routes.MONTH) { MonthReportScreen { nav.popBackStack() } }
                composable(Routes.STREAKS) { StreaksScreen { nav.popBackStack() } }
                composable(Routes.NOTIFICATIONS) {
                    val more = moreViewModel(messenger)
                    val settings by more.settings.collectAsStateWithLifecycle()
                    val strap by more.strapState.collectAsStateWithLifecycle()
                    NotificationsScreen(
                        settings, more::update, onBack = { nav.popBackStack() }, reminders = host.reminders,
                        paired = strap.link != LinkState.UNPAIRED,
                    )
                }
                composable(Routes.ABOUT) {
                    val notice = rememberNotice()
                    val version = rememberAppVersion()
                    AboutScreen(version, notice?.getOrNull(), noticeMissing = notice?.isFailure == true) { nav.popBackStack() }
                }
                composable(Routes.PAIR) {
                    val pairing = containerViewModel { c, _ -> PairingViewModel(c.strap) }
                    val strap by pairing.strapState.collectAsStateWithLifecycle()
                    val scanning by pairing.scanning.collectAsStateWithLifecycle()
                    val found by pairing.found.collectAsStateWithLifecycle()
                    val phase by pairing.phase.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) { pairing.scan() }
                    DisposableEffect(Unit) { onDispose { pairing.stopScan() } }
                    LaunchedEffect(strap.link) {
                        if (strap.link == LinkState.CONNECTED) {
                            messenger.show("${strap.name ?: "Your strap"} is connected.")
                            nav.popBackStack()
                        }
                    }
                    PairScreen(phase, scanning, found, pairing::scan, pairing::pair, fixPairing) { nav.popBackStack() }
                }
                composable(Routes.DATA) { host.Data { nav.popBackStack() } }
                composable(Routes.IMPORT) { host.Import { nav.popBackStack() } }
                composable(Routes.BREATHE) { BreatheScreen { nav.popBackStack() } }
                composable("breathe/{mode}", arguments = listOf(stringArg("mode"))) { entry ->
                    BreatheScreen(BreatheMode.valueOf(entry.arg("mode"))) { nav.popBackStack() }
                }
                composable(Routes.ZONES) { ZonesScreen { nav.popBackStack() } }
                composable(Routes.DIAGNOSTICS) { DiagnosticsScreen { nav.popBackStack() } }
                composable(Routes.UPDATES) { host.Updates { nav.popBackStack() } }
                composable(Tab.TRENDS.route) {
                    TrendsScreen(
                        onBack = null,
                        onOpenMetric = { kind -> nav.navigate(Routes.trend(kind, state.today)) },
                        onOpenDay = { date ->
                            val target = minOf(date, state.today)
                            day.shift(state.date.daysUntil(target).toLong())
                            nav.select(Tab.HOME)
                        },
                        onOpenRecap = { nav.navigate(Routes.RECAP) },
                        onOpenRecords = { nav.navigate(Routes.RECORDS) },
                        onOpenMonth = { nav.navigate(Routes.MONTH) },
                        onOpenStreaks = { nav.navigate(Routes.STREAKS) },
                    )
                }
                composable(
                    "trends/metric/{kind}/{date}",
                    arguments = listOf(stringArg("kind"), stringArg("date")),
                ) { entry ->
                    MetricTrendScreen(MetricKind.valueOf(entry.arg("kind")), entry.date("date"), onBack = { nav.popBackStack() })
                }
                composable(Routes.RECAP) { WeeklyRecapScreen { nav.popBackStack() } }
                composable(Routes.RECORDS) { RecordsScreen { nav.popBackStack() } }
                composable(Routes.ALARMS) { AlarmsScreen(onBack = { nav.popBackStack() }, onOpenPlanner = { nav.navigate(Routes.PLANNER) }) }
                composable(Routes.PLANNER) { SleepPlannerScreen { nav.popBackStack() } }
                composable("stress/{date}", arguments = listOf(stringArg("date"))) { entry ->
                    StressScreen(entry.date("date"), onBreathe = { nav.navigate(Routes.breathe(it)) }) { nav.popBackStack() }
                }
                composable("journal/{date}", arguments = listOf(stringArg("date"))) { entry ->
                    JournalScreen(
                        entry.date("date"),
                        onBack = { nav.popBackStack() },
                        onOpenInsights = { nav.navigate(Routes.JOURNAL_INSIGHTS) },
                    )
                }
                composable(Routes.JOURNAL_INSIGHTS) { JournalInsightsScreen { nav.popBackStack() } }
                composable(Routes.WORKOUTS) {
                    WorkoutsScreen(
                        onBack = { nav.popBackStack() },
                        onOpenActivity = { id, date -> nav.navigate(Routes.workout(id, date)) },
                        onStartWorkout = openWorkout,
                    )
                }
                composable(
                    "workout/{id}/{date}",
                    arguments = listOf(stringArg("id"), stringArg("date")),
                ) { entry ->
                    ActivityDetailScreen(entry.arg("id"), entry.date("date")) { nav.popBackStack() }
                }
                composable(Routes.START_WORKOUT) {
                    StartWorkoutScreen(
                        onBack = { nav.popBackStack() },
                        onStarted = {
                            nav.navigate(Routes.LIVE_WORKOUT) { popUpTo(Routes.START_WORKOUT) { inclusive = true } }
                        },
                    )
                }
                composable(Routes.LIVE_WORKOUT) {
                    LiveWorkoutScreen(
                        onBack = { nav.popBackStack() },
                        onFinished = { id ->
                            nav.navigate(Routes.workout(id, state.today)) { popUpTo(Routes.LIVE_WORKOUT) { inclusive = true } }
                        },
                    )
                }
                host.gallery?.let { gallery ->
                    composable(Routes.GALLERY) { gallery { nav.popBackStack() } }
                }
            }
        }
        AnimatedVisibility(
            visible = tab != null,
            enter = fadeIn(tween(180)) + slideInVertically(springGentle()) { it / 2 },
            exit = fadeOut(tween(130)) + slideOutVertically(tween(150)) { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            FloatingBar(
                lastTab,
                live = liveWorkout != null,
                onSelect = { nav.select(it) },
                onWorkout = openWorkout,
            )
        }
        MorningJournal(visible = tab == Tab.HOME && request == null) { nav.navigate(Routes.journal(it)) }
        AnimatedVisibility(
            visible = messenger.text != null,
            enter = fadeIn(tween(180)) + slideInVertically(springSnappy()) { it / 2 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(150)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (tab != null) FloatingBarHeight else 0.dp),
        ) {
            MessageBar(lastMessage, action = messenger.action, onAction = messenger::act)
        }
        host.UpdatePrompt(inApp) { nav.navigate(Routes.UPDATES) { launchSingleTop = true } }
    }
}

private val TabRoutes = Tab.entries.map { it.route }.toSet()
private val ModalRoutes = setOf(Routes.START_WORKOUT, Routes.LIVE_WORKOUT, Routes.PAIR)

@Composable
private fun moreViewModel(messenger: Messenger): MoreViewModel {
    val more = containerViewModel { c, _ -> MoreViewModel(c.strap, c.profile, c.settings, c.onboarding) }
    LaunchedEffect(more) { more.messages.collect(messenger::show) }
    return more
}

/** Room every tab screen leaves at the end of its scroll so the last card clears the floating bar. */
val FloatingBarHeight = 96.dp

val LocalBottomInset = staticCompositionLocalOf { 0.dp }

/** WHOOP's floating bar: a frosted pill of tabs, the selected one in white, and the round workout button beside it. */
@Composable
private fun FloatingBar(current: Tab, live: Boolean, onSelect: (Tab) -> Unit, onWorkout: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Palette.BgBottom.copy(alpha = 0.94f))))
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .height(66.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Palette.NavFill)
                .border(1.dp, Palette.NavRim, RoundedCornerShape(24.dp))
                .padding(5.dp),
        ) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                for (tab in Tab.entries) {
                    val on = tab == current
                    val tint by animateColorAsState(if (on) Palette.White else Palette.Faint, tween(200), label = "tabTint")
                    val iconScale by animateFloatAsState(
                        targetValue = if (on) 1.09f else 1f,
                        animationSpec = springBouncy(),
                        label = "tabScale",
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(19.dp))
                            .selectable(
                                selected = on,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                            ) {
                                if (!on) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(tab)
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    ) {
                        Icon(
                            tab.glyph,
                            tint,
                            22.dp,
                            modifier = Modifier.graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            },
                            filled = on,
                        )
                        Text(
                            tab.title,
                            style = label(10.sp, tint).copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        CircletButton(live, onWorkout)
    }
}

/** The round button at the end of the bar. It starts a workout, or reopens the one being recorded. */
@Composable
private fun CircletButton(live: Boolean, onClick: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "orb")
    val spin by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing)),
        label = "orbSpin",
    )
    val glow by pulse.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(tween(1100, easing = EaseOutCubic), RepeatMode.Reverse),
        label = "orbGlow",
    )
    val accent = if (live) Palette.Teal else Palette.Coach
    Box(
        Modifier
            .size(66.dp)
            .clip(CircleShape)
            .background(Palette.NavFill)
            .border(1.dp, accent.copy(alpha = if (live) glow else 0.42f), CircleShape)
            .pressable(
                pressedScale = 0.90f,
                role = Role.Button,
                onClickLabel = if (live) "Open the live activity" else "Start an activity",
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(38.dp)) {
            val ring = Brush.sweepGradient(
                if (live) listOf(Palette.Teal, Color(0xFF5EB8FF), Palette.Teal)
                else listOf(Palette.Coach, Color(0xFF5EB8FF), Color(0xFF8FB4FF), Palette.Coach),
            )
            rotate(if (live) spin else 0f) {
                drawCircle(ring, radius = size.minDimension / 2 - 1.5.dp.toPx(), style = Stroke(1.8.dp.toPx()))
            }
            val r = size.minDimension * 0.20f
            drawArc(
                if (live) Palette.Teal else Palette.White,
                40f,
                280f,
                false,
                Offset(center.x - r, center.y - r),
                Size(r * 2, r * 2),
                style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}

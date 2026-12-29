package app.circlet.ui.workout

import kotlinx.coroutines.flow.first
import app.circlet.core.UserSettings
import app.circlet.core.SettingsRepository
import app.circlet.core.UserRecords
import app.circlet.core.RecordShelf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.circlet.core.Activity
import app.circlet.core.DaySummary
import app.circlet.core.LiveWorkout
import app.circlet.core.MetricsRepository
import app.circlet.core.Outcome
import app.circlet.core.Route
import app.circlet.core.RoutePoint
import app.circlet.core.Sport
import app.circlet.core.routeKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import app.circlet.core.TimeSource
import app.circlet.core.WorkoutController
import app.circlet.ui.design.words
import app.circlet.ui.state.Loadable
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Activities of one day, newest first. */
data class ActivityDay(val date: LocalDate, val activities: List<Activity>)

data class WorkoutsPage(
    val days: List<ActivityDay>,
    /** Null when nothing is being selected; empty once selecting has started and nothing is picked yet. */
    val selected: Set<String>?,
    val mergeable: Boolean,
)

/** Every activity, by day. Holding one starts a selection to merge. */
class WorkoutsViewModel(
    metrics: MetricsRepository,
    private val workouts: WorkoutController,
    private val time: TimeSource,
) : ViewModel() {
    private val selected = MutableStateFlow<Set<String>?>(null)
    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = messageChannel.receiveAsFlow()

    val state: StateFlow<Loadable<WorkoutsPage>> = combine(metrics.observeActivities(), selected) { all, picked ->
        // Picks that have all gone, by a merge or a delete, end the selection.
        val live = picked?.intersect(all.map { it.id }.toSet())?.takeIf { it.isNotEmpty() || picked.isEmpty() }
        val zone = time.zone()
        val days = all.groupBy { localDay(it.start, zone) }.map { (date, found) -> ActivityDay(date, newestFirst(found)) }.sortedByDescending { it.date }
        val sameDay = days.firstOrNull { day -> day.activities.any { it.id in live.orEmpty() } }?.activities.orEmpty()
        Loadable.Ready(WorkoutsPage(days, live, canMerge(sameDay, live.orEmpty(), zone))) as Loadable<WorkoutsPage>
    }.catch { emit(Loadable.Failed("Your activities could not be read.")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Loadable.Loading)

    fun startSelecting() {
        selected.value = emptySet()
    }

    /** Another sport's list hides what was picked, and nothing out of sight may be merged. Selecting goes on. */
    fun dropPicks() {
        // What is shown decides: picks that have all gone have already ended the selection.
        selected.value = (state.value as? Loadable.Ready)?.value?.selected?.let { emptySet() }
    }

    /** Letting go of the last one ends the selection. */
    fun toggle(id: String) {
        selected.update { picked ->
            val held = picked.orEmpty()
            (if (id in held) held - id else held + id).takeIf { it.isNotEmpty() }
        }
    }

    fun clearSelection() {
        selected.value = null
    }

    fun merge() {
        val page = (state.value as? Loadable.Ready)?.value ?: return
        if (!page.mergeable) return
        val ids = page.selected.orEmpty().toList()
        viewModelScope.launch {
            when (val result = workouts.merge(ids)) {
                is Outcome.Ok -> {
                    selected.value = null
                    messageChannel.send("Merged")
                }
                is Outcome.Err -> messageChannel.send(result.error.words())
            }
        }
    }

    fun log(sport: Sport, start: Instant, end: Instant) {
        viewModelScope.launch {
            val result = workouts.log(sport, start, end)
            messageChannel.send(if (result is Outcome.Err) result.error.words() else "Activity added")
        }
    }
}

class ActivityDetailViewModel(
    private val metrics: MetricsRepository,
    private val workouts: WorkoutController,
    private val routes: RouteFiles,
) : ViewModel() {
    private val target = MutableStateFlow<Pair<String, LocalDate>?>(null)
    private val messageChannel = Channel<String>(Channel.BUFFERED)
    private val deletedChannel = Channel<Activity>(Channel.BUFFERED)
    val messages: Flow<String> = messageChannel.receiveAsFlow()

    /** The activity that was just deleted, so it can be offered back. */
    val deleted: Flow<Activity> = deletedChannel.receiveAsFlow()

    val state: StateFlow<Loadable<Activity>> = target.flatMapLatest<Pair<String, LocalDate>?, Loadable<Activity>> { open ->
        if (open == null) {
            flowOf(Loadable.Loading)
        } else {
            metrics.observeDay(open.second)
                .map<DaySummary, Loadable<Activity>> { day ->
                    val found = day.activities.firstOrNull { it.id == open.first }
                    if (found == null) Loadable.Failed("This activity is no longer recorded for this day.") else Loadable.Ready(found)
                }
                .catch { emit(Loadable.Failed("This activity could not be read.")) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Loadable.Loading)

    /** What the same sport usually comes to, once there is enough of it to say. */
    val usual: StateFlow<ActivityUsual?> = combine(state, metrics.observeActivities()) { shown, all ->
        (shown as? Loadable.Ready)?.value?.let { usualFor(it, all) }
    }.catch { emit(null) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The day's heart rate by minute, for the chart of the workout itself. */
    val dayHeartRate: StateFlow<List<Int?>> = target.flatMapLatest { open ->
        if (open == null) flowOf(emptyList()) else metrics.observeDay(open.second).map { it.heartRateByMinute }.catch { emit(emptyList()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun open(id: String, date: LocalDate) {
        target.value = id to date
    }

    fun delete() {
        val activity = (state.value as? Loadable.Ready)?.value ?: return
        viewModelScope.launch {
            when (val result = workouts.delete(activity.id)) {
                is Outcome.Ok -> deletedChannel.send(activity)
                is Outcome.Err -> messageChannel.send(result.error.words())
            }
        }
    }

    /** The route recorded for this activity, filtered for its sport, or null when there is none. */
    suspend fun route(id: String, sport: Sport): List<RoutePoint>? {
        val kind = sport.routeKind() ?: return null
        return withContext(Dispatchers.IO) { routes.read(id) }.let { Route.filter(it, kind) }.takeIf { it.size >= 2 }
    }
}

/** The sports to choose from. [favourites] and [recent] are empty while the user searches. */
data class SportChoice(val favourites: List<Sport>, val recent: List<Sport>, val all: List<Sport>)

private const val RECENT_SPORTS = 4

internal fun sportChoice(query: String, favourites: Set<Sport>, startedAt: Map<Sport, Long>): SportChoice {
    if (query.isNotBlank()) return SportChoice(emptyList(), emptyList(), filterSports(query))
    val liked = Sport.entries.filter { it in favourites }
    val recent = startedAt.entries.sortedByDescending { it.value }.map { it.key }.filter { it !in favourites }.take(RECENT_SPORTS)
    return SportChoice(liked, recent, Sport.entries - liked.toSet() - recent.toSet())
}

class StartWorkoutViewModel(
    private val workouts: WorkoutController,
    private val records: UserRecords,
    private val time: TimeSource,
) : ViewModel() {
    private val queryFlow = MutableStateFlow("")
    val query: StateFlow<String> = queryFlow
    val favourites: StateFlow<Set<Sport>> = records.observe(RecordShelf.FAVOURITE_SPORT)
        .map { it.keys.mapNotNull(::sportNamed).toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val sports: StateFlow<SportChoice> = combine(queryFlow, favourites, records.observe(RecordShelf.RECENT_SPORT)) { typed, liked, recent ->
        sportChoice(typed, liked, recent.mapNotNull { (name, at) -> sportNamed(name)?.let { it to (at.toLongOrNull() ?: 0L) } }.toMap())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), sportChoice("", emptySet(), emptyMap()))
    private val messageChannel = Channel<String>(Channel.BUFFERED)
    private val startedChannel = Channel<Unit>(Channel.BUFFERED)
    val messages: Flow<String> = messageChannel.receiveAsFlow()
    val started: Flow<Unit> = startedChannel.receiveAsFlow()

    fun setQuery(text: String) {
        queryFlow.value = text
    }

    fun setFavourite(sport: Sport, on: Boolean) {
        viewModelScope.launch { records.put(RecordShelf.FAVOURITE_SPORT, sport.name, if (on) "1" else null) }
    }

    fun start(sport: Sport) {
        viewModelScope.launch {
            when (val result = workouts.start(sport)) {
                is Outcome.Ok -> {
                    records.put(RecordShelf.RECENT_SPORT, sport.name, time.now().toEpochMilliseconds().toString())
                    startedChannel.send(Unit)
                }
                is Outcome.Err -> messageChannel.send(result.error.words())
            }
        }
    }

    private fun sportNamed(name: String): Sport? = Sport.entries.find { it.name == name }
}

sealed interface LiveUi {
    data object Loading : LiveUi
    data object Idle : LiveUi
    data class Recording(val live: LiveWorkout, val elapsed: Duration) : LiveUi
}

/** Distance and pace so far for the route being recorded. [recording] is false when the toggle is off. */
data class LiveRoute(val recording: Boolean, val distanceM: Double, val pace: RoutePace?)

class LiveWorkoutViewModel(
    private val workouts: WorkoutController,
    private val time: TimeSource,
    private val recorder: RouteRecording,
    private val settings: SettingsRepository,
    private val records: UserRecords,
) : ViewModel() {
    val preferences: StateFlow<UserSettings> = settings.settings

    fun setZoneBuzz(on: Boolean) {
        viewModelScope.launch { settings.update(settings.settings.value.copy(zoneBuzz = on)) }
    }

    private val messageChannel = Channel<String>(Channel.BUFFERED)
    private val finishedChannel = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = messageChannel.receiveAsFlow()
    val finished: Flow<String> = finishedChannel.receiveAsFlow()

    private val ticks: Flow<Instant> = flow {
        while (true) {
            emit(time.now())
            delay(1_000)
        }
    }

    val state: StateFlow<LiveUi> = combine(workouts.live, ticks) { live, now ->
        if (live == null) {
            LiveUi.Idle
        } else {
            LiveUi.Recording(live, live.activeDuration(now))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveUi.Loading)

    val route: StateFlow<LiveRoute> = combine(recorder.active, recorder.points, state, settings.settings) { active, points, ui, prefs ->
        val sport = (ui as? LiveUi.Recording)?.live?.sport
        val kind = sport?.routeKind()
        if (!active || kind == null || ui !is LiveUi.Recording) {
            LiveRoute(active, 0.0, null)
        } else {
            val metres = Route.distanceM(Route.filter(points, kind))
            LiveRoute(true, metres, RoutePace.of(kind, metres, ui.elapsed.inWholeSeconds, prefs.distance))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveRoute(recorder.active.value, 0.0, null))

    fun hasLocationPermission(): Boolean = recorder.hasPermission()

    fun setRecordRoute(on: Boolean) {
        if (!on) {
            recorder.stop(null)
        } else if (!recorder.start(workouts.live)) {
            messageChannel.trySend("GPS is not available. Check that location is on.")
        }
    }

    fun pause() {
        viewModelScope.launch {
            val result = workouts.pause()
            if (result is Outcome.Err) messageChannel.send(result.error.words())
        }
    }

    fun resume() {
        viewModelScope.launch {
            val result = workouts.resume()
            if (result is Outcome.Err) messageChannel.send(result.error.words())
        }
    }

    fun stop() {
        viewModelScope.launch {
            when (val result = workouts.stop()) {
                is Outcome.Ok -> {
                    recorder.stop(result.value.id)
                    // Sets logged while it ran had no activity to belong to until now.
                    val sets = records.observe(RecordShelf.STRENGTH).first()[LIVE_SETS]
                    if (sets != null) {
                        records.put(RecordShelf.STRENGTH, result.value.id, sets)
                        records.put(RecordShelf.STRENGTH, LIVE_SETS, null)
                    }
                    finishedChannel.send(result.value.id)
                }
                is Outcome.Err -> messageChannel.send(result.error.words())
            }
        }
    }
}

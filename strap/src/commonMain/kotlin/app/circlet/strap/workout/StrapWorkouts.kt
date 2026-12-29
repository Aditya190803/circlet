package app.circlet.strap.workout

import kotlin.time.Instant
import app.circlet.core.loggedActivity
import app.circlet.core.AbsentReason
import app.circlet.core.Activity
import app.circlet.core.ActivitySource
import app.circlet.core.Confidence
import app.circlet.core.CoreError
import app.circlet.core.LiveSession
import app.circlet.core.LiveStrainEstimator
import app.circlet.core.LiveWorkout
import app.circlet.core.LiveWorkoutAccumulator
import app.circlet.core.Metric
import app.circlet.core.Outcome
import app.circlet.core.Sport
import app.circlet.core.TimeSource
import app.circlet.core.WorkoutController
import app.circlet.core.WorkoutStore
import app.circlet.core.ZoneBuzzPolicy
import app.circlet.core.ZoneMinutes
import app.circlet.core.rejectedActivityWindow
import app.circlet.strap.createPlatformLock
import app.circlet.strap.withLock
import kotlin.math.roundToInt
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex

internal interface HeartDemand {
    suspend fun setWorkout(on: Boolean): Outcome<Unit>
    fun listen(listener: (Int?) -> Unit)
}

/** Live session: start, stop, heart rate, and elapsed time. Stored activities go to [WorkoutStore]. */
internal class StrapWorkouts(
    private val store: WorkoutStore,
    private val time: TimeSource,
    private val estimator: LiveStrainEstimator,
    private val heart: HeartDemand,
    private val zoneBuzz: ZoneBuzzPolicy = ZoneBuzzPolicy { false },
    private val buzzer: ZoneBuzzer = ZoneBuzzer {},
) : WorkoutController {
    private var buzzState = ZoneBuzzState()
    private val liveState = MutableStateFlow<LiveWorkout?>(null)
    private val beats = ArrayList<Int>()
    private var beatSum = 0L
    private var beatMax = 0
    private var accumulator: LiveWorkoutAccumulator? = null
    private val gate = Mutex()
    private val heartLock = createPlatformLock()

    override val live: StateFlow<LiveWorkout?> = liveState

    init {
        heart.listen { bpm -> onHeart(bpm) }
    }

    override suspend fun start(sport: Sport): Outcome<Unit> {
        if (!gate.tryLock()) return busy()
        try {
            if (liveState.value != null) return busy()
            val streaming = heart.setWorkout(true)
            if (streaming is Outcome.Err) return streaming
            val workout = LiveWorkout(
                sport = sport,
                startedAt = time.now(),
                heartRateBpm = null,
                strain = 0.0,
                caloriesKcal = 0,
                zoneMinutes = ZoneMinutes.ZERO,
                averageHeartRateBpm = null,
                maxHeartRateBpm = null,
            )
            heartLock.withLock {
                beats.clear()
                beatSum = 0L
                beatMax = 0
                accumulator = estimator.start()
                buzzState = ZoneBuzzState()
                liveState.value = workout
            }
            store.saveLive(LiveSession(workout, emptyList()))
            return Outcome.Ok(Unit)
        } finally {
            gate.unlock()
        }
    }

    /** Reloads a session saved before process death. Safe to call when nothing was saved. */
    internal suspend fun restore() {
        val saved = store.currentLive() ?: return
        if (!gate.tryLock()) return
        try {
            heartLock.withLock {
                if (liveState.value != null) return@withLock
                beats.clear()
                buzzState = ZoneBuzzState()
                beats.addAll(saved.beats)
                beatSum = saved.beats.sumOf { it.toLong() }
                beatMax = saved.beats.maxOrNull() ?: 0
                accumulator = estimator.start(saved.beats)
                liveState.value = saved.workout
            }
        } finally {
            gate.unlock()
        }
    }

    /** Asks for live heart rate again once the link is up, if a session was restored. */
    internal suspend fun onConnected() {
        if (liveState.value != null) heart.setWorkout(true)
    }

    override suspend fun pause(): Outcome<Unit> {
        if (!gate.tryLock()) return busy()
        try {
            val saved = heartLock.withLock {
                val session = liveState.value ?: return invalid("no workout is running")
                if (session.paused) return invalid("workout is already paused")
                val paused = session.copy(pausedAt = time.now())
                liveState.value = paused
                LiveSession(paused, beats.toList())
            }
            store.saveLive(saved)
            return Outcome.Ok(Unit)
        } finally {
            gate.unlock()
        }
    }

    override suspend fun resume(): Outcome<Unit> {
        if (!gate.tryLock()) return busy()
        try {
            val saved = heartLock.withLock {
                val session = liveState.value ?: return invalid("no workout is running")
                if (!session.paused) return invalid("workout is not paused")
                val running = session.closingPause(time.now())
                liveState.value = running
                LiveSession(running, beats.toList())
            }
            store.saveLive(saved)
            return Outcome.Ok(Unit)
        } finally {
            gate.unlock()
        }
    }

    override suspend fun stop(): Outcome<Activity> {
        if (!gate.tryLock()) return busy()
        try {
            if (liveState.value == null) return invalid("No workout is being recorded")
            heart.setWorkout(false)
            val activity = heartLock.withLock {
                val session = liveState.value ?: return invalid("No workout is being recorded")
                val end = time.now()
                val closed = session.closingPause(end)
                val snapshot = beats.toList()
                val numbers = accumulator?.current(closed.activeDuration(end))
                    ?: estimator.load(closed.activeDuration(end), snapshot)
                val avg = averageOrNull()
                val peak = maxOrNull()
                beats.clear()
                beatSum = 0L
                beatMax = 0
                accumulator = null
                buzzState = ZoneBuzzState()
                liveState.value = null
                Activity(
                    id = randomActivityId(),
                    source = ActivitySource.MANUAL,
                    sport = closed.sport,
                    sportConfidence = null,
                    start = closed.startedAt,
                    end = end,
                    strain = numbers.strain,
                    averageHeartRateBpm = heartMetric(avg),
                    maxHeartRateBpm = heartMetric(peak),
                    calories = numbers.calories,
                    zoneMinutes = numbers.zoneMinutes,
                    heartRateRecovery = null,
                    pausedSeconds = closed.pausedSeconds,
                    pauses = closed.pauses,
                )
            }
            store.insert(activity)
            store.saveLive(null)
            return Outcome.Ok(activity)
        } finally {
            gate.unlock()
        }
    }

    override suspend fun edit(activity: Activity): Outcome<Unit> {
        if (activity.id.isBlank()) return invalid("Activity id is empty")
        if (store.get(activity.id) == null) return invalid("No activity with that id")
        val window = rejectedActivityWindow(activity.start, activity.end, time.now())
        if (window != null) return invalid(window)
        store.update(activity)
        return Outcome.Ok(Unit)
    }

    override suspend fun delete(id: String): Outcome<Unit> {
        if (id.isBlank()) return invalid("Activity id is empty")
        store.delete(id)
        return Outcome.Ok(Unit)
    }

    override suspend fun merge(ids: List<String>): Outcome<Activity> {
        if (ids.size < 2) return invalid("Merge needs two activities")
        val found = ArrayList<Activity>(ids.size)
        for (id in ids) {
            found += store.get(id) ?: return invalid("No activity with that id")
        }
        val strain = Metric.absent<Double>(AbsentReason.NOT_ENOUGH_DATA)
        val calories = found.map { it.calories }.reduce { left, right ->
            val a = left.value
            val b = right.value
            if (a == null || b == null) Metric.absent(AbsentReason.NOT_ENOUGH_DATA)
            else Metric.of(a + b, Confidence.LOW)
        }
        val maxes = found.map { it.maxHeartRateBpm.value }
        val maxHr = if (maxes.all { it != null }) {
            Metric.of(maxes.filterNotNull().max(), Confidence.LOW)
        } else {
            Metric.absent(AbsentReason.NOT_ENOUGH_DATA)
        }
        val zones = found.map { it.zoneMinutes }.reduce { left, right -> left.plus(right) }
        val sport = found.map { it.sport }.distinct().singleOrNull() ?: Sport.OTHER
        val merged = Activity(
            id = randomActivityId(),
            source = ActivitySource.MANUAL,
            sport = sport,
            sportConfidence = null,
            start = found.minOf { it.start },
            end = found.maxOf { it.end },
            strain = strain,
            averageHeartRateBpm = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
            maxHeartRateBpm = maxHr,
            calories = calories,
            zoneMinutes = zones,
            heartRateRecovery = null,
        )
        store.insert(merged)
        found.forEach { store.delete(it.id) }
        return Outcome.Ok(merged)
    }

    override suspend fun log(sport: Sport, start: Instant, end: Instant): Outcome<Activity> {
        val window = rejectedActivityWindow(start, end, time.now())
        if (window != null) return invalid(window)
        val activity = loggedActivity(randomActivityId(), sport, start, end)
        store.insert(activity)
        return Outcome.Ok(activity)
    }

    override suspend fun restore(activity: Activity): Outcome<Unit> {
        if (activity.id.isBlank()) return invalid("Activity id is empty")
        store.update(activity)
        return Outcome.Ok(Unit)
    }

    private fun onHeart(bpm: Int?) {
        heartLock.withLock {
            val current = liveState.value ?: return
            val measured = bpm?.takeIf { it in 25..230 }
            val step = stepZoneBuzz(
                buzzState,
                measured?.let(estimator::zoneOf),
                time.now().toEpochMilliseconds(),
                zoneBuzz.enabled(),
                current.paused,
            )
            buzzState = step.state
            if (step.buzz) buzzer.buzz()
            if (current.paused) {
                if (measured != null) liveState.value = current.copy(heartRateBpm = measured)
                return
            }
            if (measured != null) {
                beats += measured
                beatSum += measured
                if (measured > beatMax) beatMax = measured
            }
            val active = accumulator ?: estimator.start(beats.dropLast(if (measured != null) 1 else 0)).also { accumulator = it }
            val numbers = active.onBeat(current.activeDuration(time.now()), measured)
            liveState.value = current.copy(
                heartRateBpm = measured,
                strain = numbers.strain.value ?: 0.0,
                caloriesKcal = numbers.calories.value ?: 0,
                zoneMinutes = numbers.zoneMinutes,
                averageHeartRateBpm = averageOrNull(),
                maxHeartRateBpm = maxOrNull(),
            )
        }
    }

    private fun heartMetric(value: Int?): Metric<Int> =
        if (value == null) Metric.absent(AbsentReason.NOT_ENOUGH_DATA)
        else Metric.of(value, Confidence.MEDIUM)

    private fun averageOrNull(): Int? =
        if (beats.isEmpty()) null else (beatSum.toDouble() / beats.size).roundToInt()

    private fun maxOrNull(): Int? = if (beats.isEmpty()) null else beatMax

    @OptIn(ExperimentalUuidApi::class)
    private fun randomActivityId(): String = Uuid.random().toString()

    private fun <T> busy(): Outcome<T> = Outcome.Err(CoreError.Busy)
    private fun <T> invalid(detail: String): Outcome<T> = Outcome.Err(CoreError.Invalid(detail))
}

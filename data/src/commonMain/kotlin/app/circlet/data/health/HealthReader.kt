package app.circlet.data.health

import app.circlet.core.StepCsv
import app.circlet.core.StepReading
import app.circlet.core.asReadings
import app.circlet.core.loggedActivity
import app.circlet.core.risen
import app.circlet.data.db.Keys
import app.circlet.data.db.KvEntity
import app.circlet.data.pipeline.RecomputePipeline
import app.circlet.data.repo.Memory
import app.circlet.data.repo.ProfileRepositoryImpl
import app.circlet.data.repo.Store
import app.circlet.data.repo.WorkoutStoreImpl
import kotlin.math.abs
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

private const val DAYS_BACK = 7
private val READ_EVERY = 15.minutes

/** A new weight rescores every stored day, so a change smaller than this is left alone. */
private const val WEIGHT_STEP_KG = 1.0

/**
 * Brings what other apps wrote to Health Connect into this store. Steps are kept beside the phone's own and
 * the larger count of the two is used for a day, so nothing is counted twice.
 */
internal class HealthReader(
    private val store: Store,
    private val memory: Memory,
    private val gateway: HealthGateway,
    private val pipeline: RecomputePipeline,
) {
    private val gate = Mutex()
    private var lastRead: Instant? = null

    suspend fun readIfDue() {
        val last = lastRead
        if (last == null || store.time.now() - last >= READ_EVERY) read()
    }

    suspend fun read() = gate.withLock {
        if (!memory.settings.value.readHealthConnect || !gateway.status(enabled = true).canRead) return@withLock
        val now = store.time.now()
        lastRead = now
        val today = now.toLocalDateTime(store.time.zone()).date
        for (back in 0 until DAYS_BACK) readSteps(today.minus(back, DateTimeUnit.DAY), now)
        readWeight(now)
        readWorkouts(now)
        pipeline.nudge()
    }

    private suspend fun readSteps(date: LocalDate, now: Instant) {
        val zone = store.time.zone()
        val until = minOf(date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone), now)
        // Two apps often hold the same walk, so one app speaks for a day: the one that saw the most.
        val best = gateway.stepsByApp(date.atStartOfDayIn(zone), until).values.map { it.asReadings() }.maxByOrNull { it.risen() }
        val text = best?.takeIf { it.risen() > 0 }?.joinToString("\n", transform = StepCsv::line) ?: return
        store.io {
            val key = healthStepsKey(date)
            if (store.database.kv().get(key) == text) return@io
            store.database.kv().put(KvEntity(key, text))
            store.database.dirty().mark(date.toString())
        }
    }

    private suspend fun readWeight(now: Instant) {
        val weight = gateway.latestWeightKg(now - 30.days) ?: return
        val profile = memory.profile.value
        val known = profile.weightKg
        if (known != null && abs(known - weight) < WEIGHT_STEP_KG) return
        ProfileRepositoryImpl(store, memory, pipeline).update(profile.copy(weightKg = weight))
    }

    private suspend fun readWorkouts(now: Instant) {
        val target = WorkoutStoreImpl(store, pipeline)
        for (workout in gateway.workouts(now - DAYS_BACK.days, now)) {
            val seen = "${Keys.HEALTH_WORKOUT}${workout.id}"
            val fresh = store.io {
                // Remembered once offered, so a workout the user deletes here does not come back.
                if (store.database.kv().get(seen) != null) return@io false
                store.database.kv().put(KvEntity(seen, workout.start.toEpochMilliseconds().toString()))
                val zone = store.time.zone()
                val date = workout.start.toLocalDateTime(zone).date
                store.database.activities().range(date.minus(1, DateTimeUnit.DAY).toString(), date.toString())
                    .none { sameWorkout(workout, it.startMillis, it.endMillis) }
            }
            if (fresh) target.insert(loggedActivity("hc-${workout.id}", workout.sport, workout.start, workout.end))
        }
    }
}

/** True when the two cover each other for at least half of the shorter one. */
internal fun sameWorkout(workout: HealthWorkout, startMillis: Long, endMillis: Long): Boolean {
    val start = workout.start.toEpochMilliseconds()
    val end = workout.end.toEpochMilliseconds()
    val shared = minOf(end, endMillis) - maxOf(start, startMillis)
    return shared * 2 >= minOf(end - start, endMillis - startMillis)
}

internal fun healthStepsKey(date: LocalDate) = "health_steps:$date"

/** The readings to use for a day: whichever source counted more. */
internal fun fullerSteps(phone: List<StepReading>, otherApp: List<StepReading>): List<StepReading> =
    if (otherApp.risen() > phone.risen()) otherApp else phone

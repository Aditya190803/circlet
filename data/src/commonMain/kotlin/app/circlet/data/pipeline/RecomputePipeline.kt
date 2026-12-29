package app.circlet.data.pipeline

import app.circlet.core.HealthKind
import app.circlet.data.db.inTransaction
import app.circlet.core.ActivitySource
import app.circlet.core.DayInput
import app.circlet.core.DaySummary
import app.circlet.data.codec.ActivityCodec
import app.circlet.data.codec.DayCodec
import app.circlet.data.codec.ProfileCodec
import app.circlet.data.codec.defaultProfile
import app.circlet.data.codec.toSample
import app.circlet.data.repo.toEdit
import app.circlet.data.db.DaySummaryEntity
import app.circlet.data.db.Keys
import app.circlet.data.db.KvEntity
import app.circlet.data.health.HealthRecordClient
import app.circlet.data.health.healthWrites
import app.circlet.data.health.writeMeasured
import app.circlet.data.importer.IMPORTED_ALGORITHM_VERSION
import app.circlet.data.repo.Store
import app.circlet.data.repo.assemble
import app.circlet.data.repo.readSettings
import kotlin.concurrent.Volatile
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

private const val HISTORY_DAYS = 60L
private const val SPARSE_HISTORY_DAYS = 14
private const val OLDER_HISTORY_DAYS = 400

internal class RecomputePipeline(
    private val store: Store,
    private val health: HealthRecordClient,
    private val onDayStored: (LocalDate, Double?) -> Unit = { _, _ -> },
) {
    private val signals = Channel<Unit>(Channel.CONFLATED)
    private val gate = kotlinx.coroutines.sync.Mutex()
    private val quiet = QuietPeriod(store.debounceMs)

    @Volatile
    private var samplesCommittedMark: TimeMark? = null

    fun start() {
        store.scope.launch {
            store.ready.await()
            // After an update every day is rescored at once, so no screen mixes old and new scores.
            markStale()
            nudge()
            for (signal in signals) {
                quiet.await(signals)
                awaitSamplesQuiet()
                recomputeDirty()
            }
        }
        store.scope.launch {
            store.ready.await()
            while (isActive) {
                delay(60_000)
                retryHealthExports()
            }
        }
    }

    fun nudge() {
        signals.trySend(Unit)
    }

    /** Samples were committed. Recompute after the drain goes quiet, not between its batches. */
    fun nudgeAfterSamples() {
        samplesCommittedMark = TimeSource.Monotonic.markNow()
        nudge()
    }

    private suspend fun awaitSamplesQuiet() {
        while (true) {
            val committed = samplesCommittedMark ?: return
            val wait = store.sampleQuietMs - committed.elapsedNow().inWholeMilliseconds
            if (wait <= 0) return
            delay(wait)
        }
    }

    internal suspend fun retryHealthExports() = gate.withLock { exportPending() }

    /** Marks every day scored by another version of the maths. Imported days keep their own scores. */
    suspend fun markStale() = store.io {
        store.database.days().staleDates(store.dayEngine.algorithmVersion, IMPORTED_ALGORITHM_VERSION)
            .forEach { store.database.dirty().mark(it) }
    }

    suspend fun recomputeDirty() {
        gate.withLock {
            var attempts = 0
            val historyCache = LinkedHashMap<String, DaySummary>()
            while (attempts++ < 8) {
                val dates = store.io { store.database.dirty().dates() }
                if (dates.isEmpty()) break
                var retry = false
                for (iso in dates) {
                    if (recomputeOne(LocalDate.parse(iso), historyCache) == Step.RETRY) retry = true
                }
                if (!retry) break
            }
            exportPending()
        }
    }

    private suspend fun recomputeOne(date: LocalDate, historyCache: LinkedHashMap<String, DaySummary>): Step {
        if (!store.ensureCloudSamples(date)) return Step.FAILED
        val iso = date.toString()
        // Retention can remove the inputs while the saved night still trains the baseline.
        val archived = store.lock.withLock {
            store.io {
                val window = sampleWindow(date, store.time.zone())
                val saved = store.database.days().get(iso)?.let { runCatching { DayCodec.decode(it.payload) }.getOrNull() }
                if (saved != null && (saved.sleep.present || saved.recovery.score.present) &&
                    store.database.samples().count(window.first, window.last) == 0L
                ) {
                    store.database.dirty().generation(iso)?.let { store.database.dirty().clear(iso, it) }
                    true
                } else false
            }
        }
        if (archived) return Step.DONE
        // Reads only. A commit that lands meanwhile bumps the generation, and the store step below retries.
        val captured = store.io { capture(date, historyCache) } ?: return Step.DONE
        val computed = try {
            store.dayEngine.computeDay(captured.input)
        } catch (error: Exception) {
            return Step.FAILED
        }
        val stored = store.lock.withLock {
            store.io {
                val current = store.database.dirty().generation(iso)
                if (current != captured.generation) return@io false
                store.database.inTransaction {
                    val blended = blendActivities(date, captured.storedActivities, computed.activities.detectedFrom(readSettings(store.database).detectMinutes))
                    store.database.activities().deleteUnlockedAutos(iso)
                    if (blended.isNotEmpty()) store.database.activities().insert(blended)
                    val visible = blended.mapNotNull { row ->
                        if (row.suppressed) null else ActivityCodec.decode(row.payload)
                    }
                    val summary = computed.copy(date = date, activities = visible)
                    store.database.days().upsert(
                        DaySummaryEntity(
                            date = iso,
                            algorithmVersion = store.dayEngine.algorithmVersion,
                            computedAtMillis = store.time.now().toEpochMilliseconds(),
                            payload = DayCodec.encode(summary),
                        ),
                    )
                    queueHealthExport(iso)
                    store.database.dirty().clear(iso, captured.generation)
                }
                true
            }
        }
        if (!stored) return Step.RETRY
        onDayStored(date, computed.heart.resting.bpm.value?.toDouble())
        historyCache[iso] = computed
        while (historyCache.size > OLDER_HISTORY_DAYS + HISTORY_DAYS + 1) {
            historyCache.remove(historyCache.keys.first())
        }
        return Step.DONE
    }

    /** Caller holds the database write lock and runs on the IO dispatcher. */
    private suspend fun queueHealthExport(iso: String) {
        val kv = store.database.kv()
        val version = maxOf((kv.get("health_version:$iso")?.toLongOrNull() ?: 0) + 1, store.time.now().toEpochMilliseconds())
        kv.put(KvEntity("health_version:$iso", version.toString()))
        kv.put(KvEntity("health_pending:$iso", version.toString()))
    }

    suspend fun queueAllHealthExports() {
        store.lock.withLock {
            store.io { store.database.days().dates().forEach { queueHealthExport(it) } }
        }
        nudge()
    }

    private suspend fun exportPending() {
        if (!store.io { store.database.kv().get(Keys.HEALTH_ENABLED) == "true" }) return
        val pending = store.io { store.database.kv().withPrefix("health_pending:") }
        for (row in pending) {
            export(LocalDate.parse(row.key.removePrefix("health_pending:")))
        }
    }

    private suspend fun capture(date: LocalDate, historyCache: LinkedHashMap<String, DaySummary>): Captured? {
        val iso = date.toString()
        val generation = store.database.dirty().generation(iso) ?: return null
        val zone = store.time.zone()
        val window = sampleWindow(date, zone)
        val samples = store.database.samples().range(window.first, window.last).map { it.toSample() }
        val historyTo = date.minus(1, DateTimeUnit.DAY).toString()
        val windowStart = date.minus(HISTORY_DAYS, DateTimeUnit.DAY).toString()
        val recentRows = store.database.days().range(windowStart, historyTo)
        // Fourteen recent nights with a recovery score are enough of a baseline.
        // Fewer than that, and an imported history older than this window still counts:
        // a row that exists but has no recovery score does not make the window "full".
        fun decoded(row: DaySummaryEntity): DaySummary? =
            (historyCache[row.date] ?: runCatching { DayCodec.decode(row.payload) }.getOrNull()).also { value ->
                if (value != null) historyCache[row.date] = value
            }
        val recentDays = recentRows.associate { row -> row.date to decoded(row) }
        val olderRows = if (recentRows.count { recentDays[it.date]?.recovery?.score?.present == true } >= SPARSE_HISTORY_DAYS) {
            emptyList()
        } else {
            store.database.days().latestBefore(windowStart, OLDER_HISTORY_DAYS).asReversed()
        }
        val decodedRows = olderRows.associate { row -> row.date to decoded(row) } + recentDays
        val historyRows = if (recentRows.count { recentDays[it.date]?.recovery?.score?.present == true } >= SPARSE_HISTORY_DAYS) {
            recentRows
        } else {
            olderRows + recentRows
        }
        val historyFrom = historyRows.firstOrNull()?.date ?: historyTo
        val historyActivities = store.database.activities().range(historyFrom, historyTo).groupBy { it.localDate }
        val history = historyRows.map { row ->
            assemble(LocalDate.parse(row.date), decodedRows[row.date], historyActivities[row.date].orEmpty())
        }
        val storedActivities = store.database.activities().forDate(iso)
        val manual = storedActivities.mapNotNull { row ->
            if (row.suppressed) return@mapNotNull null
            if (row.source != ActivitySource.MANUAL.name && !row.userEdited) return@mapNotNull null
            ActivityCodec.decode(row.payload)
        }
        val profile = store.database.profile().get()?.let { ProfileCodec.decode(it.payload) } ?: defaultProfile()
        return Captured(
            generation = generation,
            storedActivities = storedActivities,
            input = DayInput(
                date = date,
                zone = zone,
                samples = samples,
                profile = profile,
                history = history,
                manualActivities = manual,
                sleepEdit = store.database.sleepEdits().get(iso)?.toEdit(),
                now = store.time.now(),
                phoneSteps = store.readSteps(date),
            ),
        )
    }

    private suspend fun export(date: LocalDate) {
        val enabled = store.io { store.database.kv().get(Keys.HEALTH_ENABLED) == "true" }
        if (!enabled) return
        val pending = store.io { store.database.kv().get("health_pending:$date") } ?: return
        val summary = store.io {
            assemble(
                date,
                store.database.days().get(date.toString()),
                store.database.activities().forDate(date.toString()),
            )
        }
        // The phone's copy is already stored. Health Connect is a second copy and must not fail the recompute.
        try {
            val status = health.status(enabled = true)
            if (!status.available) return
            val writes = healthWrites(summary, store.time.zone(), store.time.now())
                .map { it.copy(version = pending.toLong()) }
                .filterNot { it.kind == HealthKind.STEPS && store.stepsFromOtherApp(date) }
            writeMeasured(health, writes.filter { it.kind in status.granted })
            if (writes.all { it.kind in status.granted }) {
                store.lock.withLock {
                    store.io {
                        val kv = store.database.kv()
                        if (kv.get("health_pending:$date") == pending) kv.delete("health_pending:$date")
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return
        }
    }

    private enum class Step { DONE, RETRY, FAILED }

    private data class Captured(
        val generation: Long,
        val storedActivities: List<app.circlet.data.db.ActivityEntity>,
        val input: DayInput,
    )
}

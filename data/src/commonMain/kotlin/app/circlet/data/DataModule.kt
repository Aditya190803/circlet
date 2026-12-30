package app.circlet.data

import kotlinx.coroutines.isActive
import kotlinx.coroutines.CancellationException
import app.circlet.data.repo.UserRecordsImpl
import app.circlet.core.UserRecords
import app.circlet.core.AlarmController
import app.circlet.core.DataPortability
import app.circlet.core.DayEngine
import app.circlet.core.InsightEngine
import app.circlet.core.JournalRepository
import app.circlet.core.LiveLoadEngine
import app.circlet.core.MetricsRepository
import app.circlet.core.NoCloudSync
import app.circlet.core.OnboardingState
import app.circlet.core.Outcome
import app.circlet.core.ProfileRepository
import app.circlet.core.SettingsRepository
import app.circlet.core.StrapPorts
import app.circlet.core.TimeSource
import app.circlet.core.WorkoutController
import app.circlet.data.backup.CircletDataHolder
import app.circlet.data.db.CircletDatabase
import app.circlet.data.db.Keys
import app.circlet.data.db.KvEntity
import app.circlet.data.health.HealthGateway
import app.circlet.data.health.HealthRecordClient
import app.circlet.data.pipeline.RecomputePipeline
import app.circlet.data.repo.AlarmControllerImpl
import app.circlet.data.repo.CloudBridge
import app.circlet.data.repo.DataPortabilityImpl
import app.circlet.data.repo.JournalRepositoryImpl
import app.circlet.data.repo.Memory
import app.circlet.data.repo.MetricsRepositoryImpl
import app.circlet.data.repo.OnboardingStateImpl
import app.circlet.data.repo.PlatformDataHooks
import app.circlet.data.repo.EngineLiveLoad
import app.circlet.data.repo.ProfileRepositoryImpl
import app.circlet.data.repo.SampleSinkImpl
import app.circlet.data.repo.SettingsDoubleTap
import app.circlet.data.repo.SettingsRepositoryImpl
import app.circlet.data.repo.SettingsZoneBuzz
import app.circlet.data.repo.Store
import app.circlet.data.repo.StoredSleepStage
import app.circlet.data.repo.StrapEventSinkImpl
import app.circlet.data.repo.StrapPrefsImpl
import app.circlet.data.repo.WorkoutControllerImpl
import app.circlet.data.repo.WorkoutStoreImpl
import app.circlet.data.repo.applyRetention
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

internal const val DEFAULT_DEBOUNCE_MS: Long = 1_500

/** A drain commits every second or two; recomputing between those commits held the write lock the drain needs. */
internal const val DEFAULT_SAMPLE_QUIET_MS: Long = 15_000

/**
 * Opens the on-device store.
 *
 * Implemented against `core/.../StrapPorts.kt` as it stood while this module was written
 * (the file was not in HEAD yet): [app.circlet.core.SampleSink], [app.circlet.core.StrapEventSink],
 * [app.circlet.core.StrapPrefs], [app.circlet.core.WorkoutStore], plus the sleep-stage, double-tap,
 * and live-load ports on [app.circlet.core.StrapPorts].
 *
 * The strap module owns the [WorkoutController] and [AlarmController] the UI should use.
 * Those talk to the radio. This module stores what they write, through [CircletData.ports].
 * [CircletData.workouts] and [CircletData.alarms] are the storage-only copies for a build
 * that has not wired the strap module yet: they persist rows and do not arm the strap or
 * stream heart rate.
 */
internal fun openDataModule(
    database: CircletDatabase,
    platform: PlatformDataHooks,
    health: HealthGateway,
    dayEngine: DayEngine,
    insightEngine: InsightEngine,
    time: TimeSource,
    liveLoadEngine: LiveLoadEngine = LiveLoadEngine.NONE,
    scope: CoroutineScope? = null,
    io: CoroutineDispatcher = Dispatchers.IO,
    debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    startPipeline: Boolean = true,
    healthExportClient: HealthRecordClient? = null,
    sampleQuietMs: Long = DEFAULT_SAMPLE_QUIET_MS,
    cloud: CloudBridge? = null,
): CircletData {
    val job = SupervisorJob()
    val effective = if (scope == null) {
        CoroutineScope(job + Dispatchers.Default)
    } else {
        CoroutineScope(scope.coroutineContext + job)
    }
    val store = Store(
        platform = platform,
        time = time,
        dayEngine = dayEngine,
        insightEngine = insightEngine,
        liveLoadEngine = liveLoadEngine,
        scope = effective,
        io = io,
        debounceMs = debounceMs,
        database = database,
        sampleQuietMs = sampleQuietMs,
        cloud = cloud,
    )
    val memory = Memory(store)
    val configurationReady = CompletableDeferred<Unit>()
    if (cloud == null) configurationReady.complete(Unit)
    store.cloud?.onReload = {
        memory.reload()
        store.generation.value = store.generation.value + 1
        configurationReady.complete(Unit)
    }
    val pipeline = RecomputePipeline(store, healthExportClient ?: health, onDayStored = memory::recordResting)
    val metrics = MetricsRepositoryImpl(store, pipeline)
    val portability = DataPortabilityImpl(store, memory, health, platform.portability, pipeline)
    val data = CircletData(
        job = job,
        store = store,
        memory = memory,
        pipeline = pipeline,
        portabilityImpl = portability,
        metrics = metrics,
        journal = JournalRepositoryImpl(store, memory, metrics),
        profile = ProfileRepositoryImpl(store, memory, pipeline),
        settings = SettingsRepositoryImpl(store, memory),
        records = UserRecordsImpl(store),
        onboarding = OnboardingStateImpl(store, memory),
        alarms = AlarmControllerImpl(store, memory),
        workouts = WorkoutControllerImpl(store, memory, pipeline),
        ports = StrapPorts(
            samples = SampleSinkImpl(store, pipeline),
            events = StrapEventSinkImpl(store, memory),
            prefs = StrapPrefsImpl(store, memory),
            workouts = WorkoutStoreImpl(store, pipeline),
            sleepStage = StoredSleepStage(store),
            doubleTap = SettingsDoubleTap(memory),
            liveLoad = EngineLiveLoad(store, memory),
            settings = { memory.settings.value },
            zoneBuzz = SettingsZoneBuzz(memory),
            awaitConfiguration = { configurationReady.await() },
        ),
    )
    CircletDataHolder.current = data
    effective.launch {
        try {
            withContext(io) { store.cloud?.initialize() }
            // Only a signed-in phone that started empty waits, and not forever, for its cloud history.
            if (store.cloud?.needsRestore != true) configurationReady.complete(Unit)
            else effective.launch { delay(60_000); configurationReady.complete(Unit) }
            memory.reload()
            portability.refreshHealth()
            store.ready.complete(Unit)
            store.cloud?.startWorker()
        } catch (error: Throwable) {
            store.ready.completeExceptionally(error)
        }
    }
    if (startPipeline) {
        pipeline.start()
        effective.launch {
            store.ready.await()
            while (isActive) {
                try {
                    portability.reader.readIfDue()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Another app's data must not stop this one; the next round tries again.
                }
                delay(60_000)
            }
        }
    }
    return data
}

class CircletData internal constructor(
    private val job: CompletableJob,
    private val store: Store,
    private val memory: Memory,
    private val pipeline: RecomputePipeline,
    private val portabilityImpl: DataPortabilityImpl,
    val metrics: MetricsRepository,
    val journal: JournalRepository,
    val profile: ProfileRepository,
    val settings: SettingsRepository,
    val records: UserRecords,
    val onboarding: OnboardingState,
    val alarms: AlarmController,
    val workouts: WorkoutController,
    val ports: StrapPorts,
) {
    val portability: DataPortability = portabilityImpl
    val cloud: app.circlet.core.CloudSyncController
        get() = store.cloud?.controller ?: NoCloudSync

    internal val database: CircletDatabase get() = store.database

    suspend fun awaitReady() = store.ready.await()

    /** Flushes dirty days now. Sample bursts normally wait for [DataModule.DEBOUNCE_MS]. */
    internal suspend fun recomputeNow() = pipeline.recomputeDirty()
    internal suspend fun retryHealthExports() = pipeline.retryHealthExports()

    fun healthWritePermissions(): Set<String> = portabilityImpl.writePermissions()

    /**
     * Remember the zone the stored days were computed in.
     * The first call only records [zone]. A later call with a different id marks
     * every stored day, its neighbours, and every local date the samples now fall
     * on as dirty, then asks the pipeline to recompute them off the main thread.
     */
    suspend fun noteZone(zone: TimeZone) {
        val changed = store.lock.withLock { store.io { rebaseZone(zone) } }
        if (changed) pipeline.nudge()
    }

    /**
     * Mark [dates] dirty so the pipeline recomputes them with the current clock.
     * Used when the local date rolls over and no new sample arrives to do it.
     */
    suspend fun refreshDates(dates: Collection<LocalDate>) {
        if (dates.isEmpty()) return
        store.lock.withLock {
            store.io { dates.forEach { store.database.dirty().mark(it.toString()) } }
        }
        pipeline.nudge()
    }

    private suspend fun rebaseZone(zone: TimeZone): Boolean {
        val kv = store.database.kv()
        val previous = kv.get(Keys.ZONE)
        kv.put(KvEntity(Keys.ZONE, zone.id))
        if (previous == null || previous == zone.id) return false
        val old = runCatching { TimeZone.of(previous) }.getOrNull()
        val dates = LinkedHashSet<LocalDate>()
        for (iso in store.database.days().dates()) {
            val date = runCatching { LocalDate.parse(iso) }.getOrNull() ?: continue
            dates += date
            dates += date.minus(1, DateTimeUnit.DAY)
            dates += date.plus(1, DateTimeUnit.DAY)
        }
        val first = store.database.samples().earliest()
        val last = store.database.samples().latest()
        if (first != null && last != null) {
            for (candidate in listOfNotNull(old, zone)) {
                var cursor = Instant.fromEpochSeconds(first).toLocalDateTime(candidate).date
                val end = Instant.fromEpochSeconds(last).toLocalDateTime(candidate).date
                while (cursor <= end) {
                    dates += cursor
                    cursor = cursor.plus(1, DateTimeUnit.DAY)
                }
            }
        }
        if (dates.isEmpty()) return false
        dates.forEach { store.database.dirty().mark(it.toString()) }
        return true
    }

    internal suspend fun runDueBackup(): Outcome<Unit> = portabilityImpl.runDueBackup()

    /**
     * [sampleDays] null keeps 1 Hz rows indefinitely.
     * [rawDays] is the raw-record archive window. The default seeded at creation is 14.
     */
    internal suspend fun setRetention(sampleDays: Long?, rawDays: Long) {
        require(rawDays > 0)
        store.lock.withLock {
            store.io {
                val kv = store.database.kv()
                if (sampleDays == null || sampleDays <= 0) kv.delete(Keys.SAMPLE_RETENTION)
                else kv.put(KvEntity(Keys.SAMPLE_RETENTION, sampleDays.toString()))
                kv.put(KvEntity(Keys.RAW_RETENTION, rawDays.toString()))
                applyRetention(store.database, store.time.now())
            }
        }
    }

    internal suspend fun rawRetentionDays(): Long =
        store.io { store.database.kv().get(Keys.RAW_RETENTION)?.toLongOrNull() ?: 14L }

    fun close() {
        if (CircletDataHolder.current === this) CircletDataHolder.current = null
        job.cancel()
        store.database.close()
    }
}

/** The backup worker looks the open store up by this hook. */
internal fun currentData(): CircletData? = CircletDataHolder.current

internal fun backupStamp(at: Instant): String = at.toEpochMilliseconds().toString().padStart(13, '0')

package app.circlet.data.repo

import kotlinx.coroutines.currentCoroutineContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.AbstractCoroutineContextElement
import app.circlet.data.health.healthStepsKey
import app.circlet.data.health.fullerSteps
import app.circlet.core.StepCsv
import app.circlet.core.StepReading
import app.circlet.core.SleepGoal
import app.circlet.core.HomeScore
import app.circlet.core.MetricKind
import app.circlet.core.Reminder
import app.circlet.core.ThemeStyle
import app.circlet.core.DistanceUnit
import app.circlet.core.BackupSettings
import app.circlet.core.CallSource
import app.circlet.core.ClockStyle
import app.circlet.core.DayEngine
import app.circlet.core.DoubleTapAction
import app.circlet.core.HealthConnectStatus
import app.circlet.core.InsightEngine
import app.circlet.core.JournalTag
import app.circlet.core.LIVE_RESTING_HISTORY_DAYS
import app.circlet.core.LiveLoadEngine
import app.circlet.core.LiveWorkout
import app.circlet.core.MassUnit
import app.circlet.core.OnboardingChecks
import app.circlet.core.Profile
import app.circlet.core.ScheduledAlarm
import app.circlet.core.StrapAlarm
import app.circlet.core.TimeSource
import app.circlet.core.UserSettings
import app.circlet.core.ageOn
import app.circlet.data.codec.DayCodec
import app.circlet.data.codec.LiveCodec
import app.circlet.data.codec.ProfileCodec
import app.circlet.data.codec.defaultProfile
import app.circlet.data.db.CircletDatabase
import app.circlet.data.db.Keys
import app.circlet.data.db.oldestUnsentHour
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

internal class Store(
    val platform: PlatformDataHooks,
    val time: TimeSource,
    val dayEngine: DayEngine,
    val insightEngine: InsightEngine,
    val liveLoadEngine: LiveLoadEngine = LiveLoadEngine.NONE,
    val scope: CoroutineScope,
    val io: CoroutineDispatcher,
    val debounceMs: Long,
    val database: CircletDatabase,
    /** Recompute waits this long after the last sample commit, so a history drain is not slowed by it. */
    val sampleQuietMs: Long = debounceMs,
    val cloud: CloudBridge? = null,
) {
    val generation = MutableStateFlow(0)
    val lock = Mutex()
    val ready = CompletableDeferred<Unit>()

    /**
     * Runs [block] on the storage dispatcher, inside the cloud copy's gate when there is one. The gate does not
     * let the same caller in twice, so a call made from inside another one runs in the turn it already has.
     */
    suspend fun <T> io(block: suspend () -> T): T {
        if (currentCoroutineContext()[InStorage] != null) return block()
        return withContext(io + InStorage()) { if (cloud == null) block() else cloud.local(block) }
    }

    private class InStorage : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<InStorage>
    }

    /** The step readings of [date]: this phone's own, or another app's when Health Connect knows of more. */
    suspend fun readSteps(date: LocalDate): List<StepReading> = io {
        val otherApp = database.kv().get(healthStepsKey(date))?.let { StepCsv.parse(it.lineSequence()) }.orEmpty()
        fullerSteps(platform.readPhoneSteps(date), otherApp)
    }

    /** True when the day's count came from another app, which has already told Health Connect about it. */
    suspend fun stepsFromOtherApp(date: LocalDate): Boolean = io {
        database.kv().get(healthStepsKey(date)) != null && readSteps(date) != platform.readPhoneSteps(date)
    }

    suspend fun ensureCloudSamples(date: LocalDate): Boolean = withContext(io) { cloud?.ensureSamples(date, time.zone()) ?: true }
    suspend fun prepareCloudExport() = withContext(io) { cloud?.loadForExport() }
}

internal class Memory(private val store: Store) {
    val profile = MutableStateFlow(defaultProfile())
    val settings = MutableStateFlow(defaultSettings())
    val alarms = MutableStateFlow<List<StrapAlarm>>(emptyList())
    val nextAlarm = MutableStateFlow<ScheduledAlarm?>(null)
    val tags = MutableStateFlow<List<JournalTag>>(emptyList())
    val address = MutableStateFlow<String?>(null)
    val strapName = MutableStateFlow<String?>(null)
    val lastSync = MutableStateFlow<Instant?>(null)
    val onboardingCompleted = MutableStateFlow(false)
    val checks = MutableStateFlow(blankChecks())
    val health = MutableStateFlow(HealthConnectStatus(available = false, enabled = false, granted = emptySet()))
    val backup = MutableStateFlow(defaultBackup())
    val live = MutableStateFlow<LiveWorkout?>(null)
    /** Cached measured nightly resting heart rates by date, so live workouts never query Room per beat. */
    val restingRates = MutableStateFlow<Map<LocalDate, Double>>(emptyMap())
    var liveSamples: Int = 0
    var liveTickMillis: Long = 0L
    val zoneSeconds = IntArray(6)

    suspend fun reload() = store.lock.withLock { readIntoMemory() }

    /** Updates one day's cached resting heart rate in memory after it is computed, bounded to the history window. */
    fun recordResting(date: LocalDate, bpm: Double?) {
        val today = store.time.now().toLocalDateTime(store.time.zone()).date
        val cutoff = today.minus(LIVE_RESTING_HISTORY_DAYS, DateTimeUnit.DAY)
        if (date < cutoff || date > today) return
        restingRates.update { current ->
            val trimmed = if (current.keys.any { it < cutoff }) {
                current.filterKeys { it >= cutoff }
            } else {
                current
            }
            if (bpm != null && bpm.isFinite() && bpm > 0.0) {
                if (trimmed[date] == bpm) trimmed else trimmed + (date to bpm)
            } else {
                if (date !in trimmed) trimmed else trimmed - date
            }
        }
    }

    /** Refreshes cached resting heart rates from storage after a bulk import. */
    suspend fun reloadResting() {
        val today = store.time.now().toLocalDateTime(store.time.zone()).date
        restingRates.value = store.io { readRestingRates(store.database, today) }
    }

    /** Caller holds [Store.lock]. A restore uses this so it does not take the lock twice. */
    suspend fun readIntoMemory() {
        val today = store.time.now().toLocalDateTime(store.time.zone()).date
        val loaded = store.io {
            val db = store.database
            applyRetention(db, store.time.now())
            Loaded(
                profile = db.profile().get()?.let { ProfileCodec.decode(it.payload) } ?: defaultProfile(),
                settings = readSettings(db),
                alarms = db.alarms().all().map { it.toAlarm() },
                tags = db.journal().tags().map { JournalTag(it.id, it.name, it.builtIn) },
                address = db.kv().get(Keys.PAIRED_ADDRESS),
                name = db.kv().get(Keys.PAIRED_NAME),
                lastSync = db.kv().get(Keys.LAST_SYNC)?.toLongOrNull()?.let(Instant::fromEpochMilliseconds),
                onboarding = db.kv().get(Keys.ONBOARDING) == "true",
                backup = readBackup(db),
                healthEnabled = db.kv().get(Keys.HEALTH_ENABLED) == "true",
                live = db.liveWorkout().get()?.let { LiveCodec.decode(it.payload) },
                restingRates = readRestingRates(db, today),
            )
        }
        profile.value = loaded.profile
        settings.value = loaded.settings
        alarms.value = loaded.alarms
        tags.value = loaded.tags
        address.value = loaded.address
        strapName.value = loaded.name
        lastSync.value = loaded.lastSync
        onboardingCompleted.value = loaded.onboarding
        backup.value = loaded.backup
        restingRates.value = loaded.restingRates
        val storedLive = loaded.live
        live.value = storedLive?.workout
        liveSamples = storedLive?.samples ?: 0
        liveTickMillis = storedLive?.lastTickMillis ?: 0L
        zoneSeconds.fill(0)
        val enabled = loaded.healthEnabled
        health.value = health.value.copy(enabled = enabled, granted = if (enabled) health.value.granted else emptySet())
        publishNext()
        refreshChecks()
    }

    fun publishNext() {
        val now = store.time.now()
        val zone = store.time.zone()
        nextAlarm.value = alarms.value.mapNotNull { alarm ->
            alarm.nextFire(now, zone)?.let { ScheduledAlarm(alarm, it) }
        }.minByOrNull { it.at }
    }

    fun refreshChecks() {
        val today = store.time.now().toLocalDateTime(store.time.zone()).date
        val device = store.platform.readDeviceChecks()
        val body = profile.value
        checks.value = OnboardingChecks(
            bluetoothScan = device.scan,
            bluetoothConnect = device.connect,
            notifications = device.notifications,
            batteryOptimisationExempt = device.battery,
            companionDeviceAssociated = device.companion,
            profileSaved = body.heightCm != null && body.weightKg != null &&
                body.ageOn(today) != null && body.sex != app.circlet.core.Sex.UNSPECIFIED,
            strapPaired = !address.value.isNullOrBlank(),
            firstSyncFinished = lastSync.value != null,
        )
    }
}

private data class Loaded(
    val profile: Profile,
    val settings: UserSettings,
    val alarms: List<StrapAlarm>,
    val tags: List<JournalTag>,
    val address: String?,
    val name: String?,
    val lastSync: Instant?,
    val onboarding: Boolean,
    val backup: BackupSettings,
    val healthEnabled: Boolean,
    val live: app.circlet.data.codec.StoredLive?,
    val restingRates: Map<LocalDate, Double>,
)

private suspend fun readRestingRates(db: CircletDatabase, today: LocalDate): Map<LocalDate, Double> {
    val from = today.minus(LIVE_RESTING_HISTORY_DAYS, DateTimeUnit.DAY)
    val out = LinkedHashMap<LocalDate, Double>()
    for (row in db.days().range(from.toString(), today.toString())) {
        val date = runCatching { LocalDate.parse(row.date) }.getOrNull() ?: continue
        val bpm = runCatching { DayCodec.decode(row.payload).heart.resting.bpm.value?.toDouble() }.getOrNull() ?: continue
        if (bpm.isFinite() && bpm > 0.0) out[date] = bpm
    }
    return out
}

internal fun defaultSettings(): UserSettings = UserSettings(
    mass = MassUnit.KILOGRAM,
    clock = ClockStyle.MATCH_SYSTEM,
    doubleTap = DoubleTapAction.STOP_ALARM,
    heartRateBroadcast = false,
    zoneBuzz = false,
)

internal fun defaultBackup(): BackupSettings = BackupSettings(
    enabled = false,
    interval = 24.hours,
    folderUri = null,
    lastBackup = null,
)

internal fun blankChecks(): OnboardingChecks = OnboardingChecks(
    bluetoothScan = false,
    bluetoothConnect = false,
    notifications = false,
    batteryOptimisationExempt = false,
    companionDeviceAssociated = false,
    profileSaved = false,
    strapPaired = false,
    firstSyncFinished = false,
)

internal suspend fun readSettings(db: CircletDatabase): UserSettings {
    val defaults = defaultSettings()
    return UserSettings(
        mass = db.kv().get(Keys.MASS)?.let { runCatching { MassUnit.valueOf(it) }.getOrNull() } ?: defaults.mass,
        clock = db.kv().get(Keys.CLOCK)?.let { runCatching { ClockStyle.valueOf(it) }.getOrNull() } ?: defaults.clock,
        doubleTap = db.kv().get(Keys.DOUBLE_TAP)?.let { runCatching { DoubleTapAction.valueOf(it) }.getOrNull() } ?: defaults.doubleTap,
        heartRateBroadcast = db.kv().get(Keys.HR_BROADCAST) == "true",
        offWristAlerts = db.kv().get(Keys.OFF_WRIST_ALERTS)?.let { it == "true" } ?: defaults.offWristAlerts,
        lowBatteryAlerts = db.kv().get(Keys.LOW_BATTERY_ALERTS)?.let { it == "true" } ?: defaults.lowBatteryAlerts,
        lowBatteryThreshold = db.kv().get(Keys.LOW_BATTERY_THRESHOLD)?.toIntOrNull()?.takeIf { it in 1..99 }
            ?: defaults.lowBatteryThreshold,
        quietStartMinute = db.kv().get(Keys.QUIET_START)?.toIntOrNull()?.takeIf { it in 0..1439 },
        quietEndMinute = db.kv().get(Keys.QUIET_END)?.toIntOrNull()?.takeIf { it in 0..1439 },
        countPhoneSteps = db.kv().get(Keys.PHONE_STEPS) == "true",
        zoneBuzz = db.kv().get(Keys.ZONE_BUZZ) == "true",
        callBuzz = db.kv().get(Keys.CALL_BUZZ).orEmpty().split(',')
            .mapNotNull { name -> runCatching { CallSource.valueOf(name) }.getOrNull() }
            .toSet(),
        findPhone = db.kv().get(Keys.FIND_PHONE) == "true",
        distance = named<DistanceUnit>(db.kv().get(Keys.DISTANCE)) ?: defaults.distance,
        theme = named<ThemeStyle>(db.kv().get(Keys.THEME)) ?: defaults.theme,
        reminders = db.kv().get(Keys.REMINDERS)?.let { names<Reminder>(it).toSet() } ?: defaults.reminders,
        stepGoal = db.kv().get(Keys.STEP_GOAL)?.toIntOrNull()?.takeIf { it > 0 },
        dashboard = db.kv().get(Keys.DASHBOARD)?.let { names<MetricKind>(it).distinct() }.orEmpty(),
        plannerWakeMinute = db.kv().get(Keys.PLANNER_WAKE)?.toIntOrNull()?.takeIf { it in 0..1439 },
        plannerGoal = named<SleepGoal>(db.kv().get(Keys.PLANNER_GOAL)) ?: defaults.plannerGoal,
        readHealthConnect = db.kv().get(Keys.READ_HEALTH) == "true",
        cycleTracking = db.kv().get(Keys.CYCLE_TRACKING)?.toBooleanStrictOrNull(),
        askYesterday = db.kv().get(Keys.ASK_YESTERDAY) != "false",
        detectMinutes = db.kv().get(Keys.DETECT_MINUTES)?.toIntOrNull()?.takeIf { it >= 0 } ?: defaults.detectMinutes,
        hiddenScores = db.kv().get(Keys.HIDDEN_SCORES)?.let { names<HomeScore>(it).toSet() }.orEmpty(),
    )
}

private inline fun <reified T : Enum<T>> named(value: String?): T? = enumValues<T>().find { it.name == value }

/** A stored list of enum names. A name this version does not know is left out. */
private inline fun <reified T : Enum<T>> names(value: String): List<T> = value.split(',').mapNotNull { named<T>(it) }

internal suspend fun readBackup(db: CircletDatabase): BackupSettings {
    val defaults = defaultBackup()
    return BackupSettings(
        enabled = db.kv().get(Keys.BACKUP_ENABLED) == "true",
        interval = db.kv().get(Keys.BACKUP_INTERVAL)?.toLongOrNull()?.milliseconds ?: defaults.interval,
        folderUri = db.kv().get(Keys.BACKUP_FOLDER),
        lastBackup = db.kv().get(Keys.LAST_BACKUP)?.toLongOrNull()?.let(Instant::fromEpochMilliseconds),
    )
}

internal suspend fun applyRetention(db: CircletDatabase, now: Instant) {
    val rawDays = db.kv().get(Keys.RAW_RETENTION)?.toLongOrNull() ?: 14L
    if (rawDays > 0) db.rawRecords().deleteBefore((now - rawDays.days).epochSeconds)
    val sampleDays = db.kv().get(Keys.SAMPLE_RETENTION)?.toLongOrNull()
    if (sampleDays != null && sampleDays > 0) {
        val cutoff = (now - sampleDays.days).epochSeconds
        // An hour still waiting for its cloud upload is kept until Firebase has it.
        val waiting = db.oldestUnsentHour()?.let { it * 3600 }
        db.samples().deleteBefore(if (waiting == null) cutoff else minOf(cutoff, waiting))
    }
}

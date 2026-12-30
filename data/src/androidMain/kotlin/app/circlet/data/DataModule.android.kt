package app.circlet.data

import android.content.Context
import app.circlet.core.DayEngine
import app.circlet.core.InsightEngine
import app.circlet.core.LiveLoadEngine
import app.circlet.core.TimeSource
import app.circlet.data.cloud.FirebaseCloud
import app.circlet.data.cloud.FirebaseCloudSession
import app.circlet.data.db.CircletDatabase
import app.circlet.data.db.openDatabase
import app.circlet.data.health.HealthConnectGateway
import app.circlet.data.health.HealthRecordClient
import app.circlet.data.repo.AndroidCloudBridge
import app.circlet.data.repo.AndroidPlatformDataHooks
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

object DataModule {
    const val DEBOUNCE_MS: Long = DEFAULT_DEBOUNCE_MS

    const val SAMPLE_QUIET_MS: Long = DEFAULT_SAMPLE_QUIET_MS

    fun open(
        context: Context,
        dayEngine: DayEngine,
        insightEngine: InsightEngine,
        time: TimeSource,
        liveLoadEngine: LiveLoadEngine = LiveLoadEngine.NONE,
    ): CircletData = open(
        context = context,
        dayEngine = dayEngine,
        insightEngine = insightEngine,
        time = time,
        database = null,
        scope = null,
        io = Dispatchers.IO,
        debounceMs = DEBOUNCE_MS,
        startPipeline = true,
        sampleQuietMs = SAMPLE_QUIET_MS,
        cloudSession = FirebaseCloud.session(context),
        liveLoadEngine = liveLoadEngine,
    )

    internal fun open(
        context: Context,
        dayEngine: DayEngine,
        insightEngine: InsightEngine,
        time: TimeSource,
        database: CircletDatabase?,
        scope: CoroutineScope?,
        io: CoroutineDispatcher,
        debounceMs: Long,
        startPipeline: Boolean,
        healthExportClient: HealthRecordClient? = null,
        sampleQuietMs: Long = debounceMs,
        cloudSession: FirebaseCloudSession? = null,
        liveLoadEngine: LiveLoadEngine = LiveLoadEngine.NONE,
    ): CircletData {
        val appContext = context.applicationContext
        val db = database ?: openDatabase(appContext)
        return openDataModule(
            database = db,
            platform = AndroidPlatformDataHooks(appContext),
            health = HealthConnectGateway(appContext),
            dayEngine = dayEngine,
            insightEngine = insightEngine,
            time = time,
            liveLoadEngine = liveLoadEngine,
            scope = scope,
            io = io,
            debounceMs = debounceMs,
            startPipeline = startPipeline,
            healthExportClient = healthExportClient,
            sampleQuietMs = sampleQuietMs,
            cloud = cloudSession?.let { AndroidCloudBridge(db, it) },
        )
    }
}

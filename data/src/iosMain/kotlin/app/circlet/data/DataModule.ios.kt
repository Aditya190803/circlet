package app.circlet.data

import app.circlet.core.DayEngine
import app.circlet.core.InsightEngine
import app.circlet.core.LiveLoadEngine
import app.circlet.core.TimeSource
import app.circlet.data.db.openIosDatabase
import app.circlet.data.health.UnavailableHealthGateway
import app.circlet.data.repo.IosPlatformDataHooks

/** iOS has no Health Connect and no cloud backup yet: health is unavailable and the cloud is off. */
object DataModule {
    fun open(
        dayEngine: DayEngine,
        insightEngine: InsightEngine,
        time: TimeSource,
        liveLoadEngine: LiveLoadEngine = LiveLoadEngine.NONE,
    ): CircletData = openDataModule(
        database = openIosDatabase(),
        platform = IosPlatformDataHooks(),
        health = UnavailableHealthGateway,
        dayEngine = dayEngine,
        insightEngine = insightEngine,
        time = time,
        liveLoadEngine = liveLoadEngine,
    )
}

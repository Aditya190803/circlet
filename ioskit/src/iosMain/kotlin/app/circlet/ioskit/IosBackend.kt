package app.circlet.ioskit

import app.circlet.AppContainer
import app.circlet.analytics.engine.CircletDayEngine
import app.circlet.analytics.engine.circletInsightEngine
import app.circlet.analytics.engine.circletLiveLoadEngine
import app.circlet.analytics.strain.defaultZoneBounds
import app.circlet.core.SystemTimeSource
import app.circlet.core.ZoneDefaults
import app.circlet.data.CircletData
import app.circlet.data.DataModule
import app.circlet.strap.StrapBindings
import app.circlet.strap.createIosStrapModule
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSLog

/**
 * The iPhone's backend: the Room database and the CoreBluetooth strap link, opened once per process.
 * Storage comes first because the strap link writes through its ports.
 */
internal object IosBackend {
    private class Opened(val data: CircletData, val strap: StrapBindings)

    private val opened: Opened by lazy {
        val data = DataModule.open(CircletDayEngine(), circletInsightEngine(), SystemTimeSource, circletLiveLoadEngine())
        Opened(data, createIosStrapModule(data.ports, SystemTimeSource))
    }

    /** Called on the main thread at launch. A failure here is shown, with a retry, by the root screen. */
    fun start() {
        runCatching { opened }.onFailure { NSLog("Circlet could not open its storage: %@", it.toString()) }
    }

    /** Blocking: waits for storage to be ready. */
    fun container(): AppContainer {
        val data = opened.data
        val strap = opened.strap
        runBlocking { data.awaitReady() }
        return AppContainer(
            time = SystemTimeSource,
            metrics = data.metrics,
            strap = strap.strap,
            alarms = strap.alarms,
            workouts = strap.workouts,
            journal = data.journal,
            profile = data.profile,
            settings = data.settings,
            portability = data.portability,
            onboarding = data.onboarding,
            zoneDefaults = ZoneDefaults { profile, on, resting -> defaultZoneBounds(profile, on, resting) },
            diagnostics = strap.diagnostics,
            cloud = data.cloud,
            records = data.records,
        )
    }
}

package app.circlet.strap

import app.circlet.core.Haptic
import app.circlet.core.StrapPorts
import app.circlet.core.SystemTimeSource
import app.circlet.core.TimeSource
import app.circlet.strap.alarm.StrapAlarms
import app.circlet.strap.diag.openIosSyncDiagnostics
import app.circlet.strap.link.CoreBluetoothGattTransport
import app.circlet.strap.link.GattOperationQueue
import app.circlet.strap.link.StrapLink
import app.circlet.strap.workout.StrapWorkouts
import app.circlet.strap.workout.ZoneBuzzer
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Opens the iOS strap module, returning the same [StrapBindings] contract that Android's
 * `StrapModule.open` exposes.
 *
 * Call once during app launch so CoreBluetooth state restoration attaches to the same
 * [restoreIdentifier] immediately. Features with no iOS equivalent (Android foreground service,
 * WorkManager watchdog, CompanionDeviceManager, and incoming-call notification buzz) are omitted
 * rather than simulated.
 */
fun createIosStrapModule(
    ports: StrapPorts,
    time: TimeSource = SystemTimeSource,
    restoreIdentifier: String = CoreBluetoothGattTransport.DEFAULT_RESTORE_IDENTIFIER,
): StrapBindings {
    val diagnostics = openIosSyncDiagnostics()
    val failures = CoroutineExceptionHandler { _, failure ->
        diagnostics.swallowed("strap", failure)
    }
    // Serialize link state with UI commands on the main dispatcher; CoreBluetooth I/O runs on its own serial queue.
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + failures)
    val host = IosHost()
    val transport = CoreBluetoothGattTransport(restoreIdentifier, diagnostics)
    val link = StrapLink(
        transport = transport,
        queue = GattOperationQueue(8.seconds),
        ports = ports,
        time = time,
        scope = scope,
        host = host,
        diag = diagnostics,
    )
    val alarms = StrapAlarms(ports.prefs, time, ports.sleepStage, ports.doubleTap, link)
    val workouts = StrapWorkouts(
        ports.workouts,
        time,
        ports.liveLoad,
        link,
        ports.zoneBuzz,
        ZoneBuzzer { scope.launch { link.buzz(Haptic.TEST) } },
    )
    var configurationReady = false
    link.onSessionReady = {
        if (configurationReady) {
            alarms.onConnected()
            workouts.onConnected()
        }
    }
    // iOS has no background incoming-call notification listener, so double-tap goes straight to alarms.
    link.onDoubleTap = { alarms.onDoubleTap() }
    link.onAlarmFired = { alarms.onFired() }
    scope.launch {
        ports.awaitConfiguration()
        alarms.load()
        workouts.restore()
        configurationReady = true
        alarms.watch(scope)
        link.configurationReady()
    }
    scope.launch {
        link.start()
    }
    return StrapBindings(link, alarms, workouts, diagnostics)
}

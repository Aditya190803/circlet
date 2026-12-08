package app.circlet.strap

import app.circlet.core.AlarmController
import app.circlet.core.StrapController
import app.circlet.core.SyncDiagnostics
import app.circlet.core.WorkoutController

/**
 * The controllers the application puts on its container.
 * [strap] is the Bluetooth link, [alarms] the on-strap wake alarm, [workouts] the live session.
 */
data class StrapBindings(
    val strap: StrapController,
    val alarms: AlarmController,
    val workouts: WorkoutController,
    val diagnostics: SyncDiagnostics,
)

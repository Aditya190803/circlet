package app.circlet.ui.workout

import androidx.compose.runtime.Composable
import app.circlet.core.LiveWorkout
import app.circlet.core.RoutePoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The GPS route stored for each activity. */
interface RouteFiles {
    fun read(id: String): List<RoutePoint>

    fun delete(id: String)

    /** Where routes are never recorded. */
    object None : RouteFiles {
        override fun read(id: String): List<RoutePoint> = emptyList()

        override fun delete(id: String) = Unit
    }
}

/** Records GPS fixes for the running workout. */
interface RouteRecording {
    /** Every fix kept so far for the running workout. */
    val points: StateFlow<List<RoutePoint>>
    val active: StateFlow<Boolean>

    fun hasPermission(): Boolean

    /** Starts recording the workout in [flow]. False when the sport has no route, permission is missing or GPS is unavailable. */
    fun start(flow: StateFlow<LiveWorkout?>): Boolean

    /** Stops recording. The route is kept under [activityId], or discarded when it is null. */
    fun stop(activityId: String?)

    /** Stands in where the host records no routes, so the live view model needs no special case. */
    object None : RouteRecording {
        override val points: StateFlow<List<RoutePoint>> = MutableStateFlow(emptyList())
        override val active: StateFlow<Boolean> = MutableStateFlow(false)

        override fun hasPermission(): Boolean = false

        override fun start(flow: StateFlow<LiveWorkout?>): Boolean = false

        override fun stop(activityId: String?) = Unit
    }
}

/** Asks for location access; [onResult] runs once the system dialog closes. */
@Composable
internal expect fun rememberLocationRequest(onResult: () -> Unit): () -> Unit

/**
 * Saves a GPX file to a place the user picks. [gpx] is read when the place is chosen and may be null
 * when there is nothing to save by then; [onSaved] reports whether the write worked.
 */
@Composable
internal expect fun rememberGpxSaver(gpx: () -> String?, onSaved: (Boolean) -> Unit): (fileName: String) -> Unit

package app.circlet.ui

import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import app.circlet.AppContainer
import app.circlet.core.CloudSyncController
import app.circlet.ui.workout.RouteFiles
import app.circlet.ui.workout.RouteRecording

/**
 * What the shared screens need from the app around them. Android's activity and the iPhone's
 * view controller each provide one; features a platform lacks are answered here.
 */
interface CircletHost {
    /** A screen something outside the app asked for: a notification, a widget or an icon shortcut. The shell clears it once opened. */
    val openRequests: MutableStateFlow<OpenRequest?> get() = NoRequests

    /** Opens storage and the strap link. Blocking: the root calls it off the main thread. */
    fun openContainer(): AppContainer

    val cloud: CloudSyncController

    fun cloudPromptDismissed(): Boolean

    fun dismissCloudPrompt()

    val routeFiles: RouteFiles

    /** Null where workouts cannot record a GPS route; the route card is then left out. */
    val routeRecording: RouteRecording?

    /** False where the app cannot post reminders on its own. */
    val reminders: Boolean get() = true

    /** The debug screen gallery, or null. */
    val gallery: (@Composable (onBack: () -> Unit) -> Unit)?

    /** More › Cloud and data. */
    @Composable
    fun Data(onBack: () -> Unit)

    /** More › Import WHOOP history. */
    @Composable
    fun Import(onBack: () -> Unit)

    /** The line under More › App updates, or null to leave the row out. */
    @Composable
    fun updateLine(): String?

    /** More › App updates. */
    @Composable
    fun Updates(onBack: () -> Unit)

    /** Offers a newer release over the app while [inApp]. [onInstall] opens the updates screen. */
    @Composable
    fun UpdatePrompt(inApp: Boolean, onInstall: () -> Unit)
}

/** Screens that can be opened from outside the app. */
enum class OpenRequest { HOME, START_ACTIVITY, JOURNAL, PLANNER, RECAP, STEPS, STRAIN }

private val NoRequests = MutableStateFlow<OpenRequest?>(null)

val LocalHost = staticCompositionLocalOf<CircletHost> { error("CircletRoot provides the host") }

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("CircletRoot provides the container") }

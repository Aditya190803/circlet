package app.circlet

import kotlinx.coroutines.flow.MutableStateFlow
import app.circlet.ui.OpenRequest
import app.circlet.remind.EXTRA_OPEN
import android.content.Intent
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.circlet.core.CloudSyncController
import app.circlet.route.RouteRecorder
import app.circlet.route.RouteStore
import app.circlet.ui.CircletHost
import app.circlet.ui.debug.DebugHooks
import app.circlet.ui.more.UpdateSheet
import app.circlet.ui.more.UpdatesScreen
import app.circlet.ui.more.updateSummary
import app.circlet.ui.portability.DataScreen
import app.circlet.ui.portability.ImportScreen
import app.circlet.ui.workout.RouteFiles
import app.circlet.ui.workout.RouteRecording
import app.circlet.update.Updater

/** The Android pieces behind the shared screens: the real backend, the updater, routes and the Data screens. */
class AndroidHost(context: Context) : CircletHost {
    private val app = context.applicationContext
    private val prompts = app.getSharedPreferences("circlet_ui", Context.MODE_PRIVATE)

    override fun openContainer(): AppContainer = AppContainer.get(app)

    override val cloud: CloudSyncController by lazy { AppBootstrap.cloud(app) }

    override fun cloudPromptDismissed(): Boolean = prompts.getBoolean("cloud_prompt_dismissed", false)

    override fun dismissCloudPrompt() {
        prompts.edit().putBoolean("cloud_prompt_dismissed", true).apply()
    }

    override val routeFiles: RouteFiles by lazy { RouteStore(app) }

    override val routeRecording: RouteRecording get() = RouteRecorder.get(app)

    override val openRequests = MutableStateFlow<OpenRequest?>(null)

    /** Takes the screen a launch intent names, once. */
    fun take(intent: Intent?) {
        val name = intent?.getStringExtra(EXTRA_OPEN) ?: return
        intent.removeExtra(EXTRA_OPEN)
        openRequests.value = OpenRequest.entries.find { it.name == name }
    }

    override val gallery = DebugHooks.gallery

    @Composable
    override fun Data(onBack: () -> Unit) = DataScreen(onBack)

    @Composable
    override fun Import(onBack: () -> Unit) = ImportScreen(onBack)

    @Composable
    override fun updateLine(): String {
        val updater = rememberUpdater()
        val updateState by updater.state.collectAsStateWithLifecycle()
        return updateSummary(updater.installed, updateState)
    }

    @Composable
    override fun Updates(onBack: () -> Unit) {
        val context = LocalContext.current
        val updater = rememberUpdater()
        val updateState by updater.state.collectAsStateWithLifecycle()
        val automatic by updater.automatic.collectAsStateWithLifecycle()
        LifecycleResumeEffect(updater) {
            updater.resumeAfterPermission()
            onPauseOrDispose {}
        }
        UpdatesScreen(
            updater.installed, updater.supported, updateState, automatic,
            onCheck = { updater.check() },
            onInstall = updater::install,
            onAutomatic = updater::setAutomatic,
            onAllow = { runCatching { context.startActivity(updater.permissionSettings()) } },
            onBack = onBack,
        )
    }

    @Composable
    override fun UpdatePrompt(inApp: Boolean, onInstall: () -> Unit) {
        val updater = rememberUpdater()
        val updatePrompt by updater.prompt.collectAsStateWithLifecycle()
        LaunchedEffect(updater) { updater.checkIfDue() }
        val offered = updatePrompt
        if (offered != null && inApp) {
            UpdateSheet(
                offered,
                onInstall = {
                    updater.install(offered)
                    onInstall()
                },
                onLater = { updater.dismiss(offered) },
            )
        }
    }

    @Composable
    private fun rememberUpdater(): Updater {
        val context = LocalContext.current
        return remember { Updater.get(context) }
    }
}

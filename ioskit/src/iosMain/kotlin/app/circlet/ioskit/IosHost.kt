package app.circlet.ioskit

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import app.circlet.AppContainer
import app.circlet.core.CloudSyncController
import app.circlet.core.NoCloudSync
import app.circlet.ui.CircletHost
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.body
import app.circlet.ui.workout.RouteFiles
import app.circlet.ui.workout.RouteRecording

/**
 * What the shared screens get on the iPhone. Cloud backup, Health Connect, export and restore,
 * WHOOP import, GPS routes and the in-app updater have no iOS backend, so they are left out or
 * answered with one line.
 */
internal object IosHost : CircletHost {
    override fun openContainer(): AppContainer = IosBackend.container()

    override val cloud: CloudSyncController = NoCloudSync

    override fun cloudPromptDismissed(): Boolean = true

    override fun dismissCloudPrompt() = Unit

    override val routeFiles: RouteFiles = RouteFiles.None

    override val routeRecording: RouteRecording? = null

    override val reminders: Boolean = false

    override val gallery: (@Composable (onBack: () -> Unit) -> Unit)? = null

    @Composable
    override fun Data(onBack: () -> Unit) =
        NotOnIPhone("Cloud and data", "Cloud backup, Health Connect, export and restore are not available on iPhone.", onBack)

    @Composable
    override fun Import(onBack: () -> Unit) =
        NotOnIPhone("Import WHOOP history", "Importing WHOOP history is not available on iPhone.", onBack)

    @Composable
    override fun updateLine(): String = UPDATES_LINE

    @Composable
    override fun Updates(onBack: () -> Unit) = NotOnIPhone("App updates", UPDATES_LINE, onBack)

    @Composable
    override fun UpdatePrompt(inApp: Boolean, onInstall: () -> Unit) = Unit

    private const val UPDATES_LINE = "Updates come through AltStore"
}

@Composable
private fun NotOnIPhone(title: String, line: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        DetailHeader(title, onBack = onBack)
        ScreenColumn {
            Card { Text(line, style = body(14.sp)) }
        }
    }
}

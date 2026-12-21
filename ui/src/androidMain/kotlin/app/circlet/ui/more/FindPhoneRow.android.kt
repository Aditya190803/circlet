package app.circlet.ui.more

import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.SmallButton
import app.circlet.ui.design.Toggle

@Composable
actual fun FindPhoneRow(on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val dndAccess = remember(refresh) {
        context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
    }
    Divider()
    ListRow(
        "Find my phone",
        Glyph.Bell,
        "Double tap the strap three times in a row, a few seconds apart. It buzzes after the first two. This phone rings at full volume, even on silent. Double tap once more to stop it.",
        enabled = enabled,
    ) {
        Toggle(on, "Find my phone", enabled = enabled, onChange = onChange)
    }
    if (on && !dndAccess) {
        ListRow("Do Not Disturb access", subtitle = "Lets the ringing get through Do Not Disturb. Circlet turns it back on when the ringing stops") {
            SmallButton("Allow") {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }
}

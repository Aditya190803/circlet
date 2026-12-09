package app.circlet.ui.strap

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.SmallButton
import app.circlet.ui.design.body
import app.circlet.ui.design.title

/**
 * The three Android settings the strap link depends on, read from the system each time the
 * screen resumes, with the calls that ask for them.
 */
class Access(
    val nearby: Boolean,
    val notifications: Boolean,
    val battery: Boolean,
    val requestNearby: () -> Unit,
    val requestNotifications: () -> Unit,
    val requestBattery: () -> Unit,
)

@Composable
expect fun rememberAccess(): Access

/** The three access rows, each with a tick when granted and an ALLOW button when not. */
@Composable
fun AccessRows(access: Access) {
    AccessRow(Glyph.Bluetooth, "Nearby devices", "Required. Finds and connects to the strap.", access.nearby, access.requestNearby)
    Divider()
    AccessRow(
        Glyph.Bell, "Notifications", "Shows the quiet status entry Android requires for a background connection.",
        access.notifications, access.requestNotifications,
    )
    Divider()
    AccessRow(Glyph.Power, "Unrestricted battery", "Stops Android from pausing sync while you sleep.", access.battery, access.requestBattery)
}

@Composable
fun AccessRow(glyph: Glyph, name: String, reason: String, done: Boolean, onAllow: () -> Unit) {
    Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(glyph, Palette.White, 24.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = title(17.sp))
            Text(reason, style = body(13.sp, Palette.Faint))
        }
        Spacer(Modifier.width(10.dp))
        if (done) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(Shapes.pill)
                    .background(Palette.Teal)
                    .semantics { contentDescription = "$name allowed" },
                contentAlignment = Alignment.Center,
            ) { Icon(Glyph.Check, Palette.BgBottom, 18.dp) }
        } else {
            SmallButton("Allow", onClick = onAllow)
        }
    }
}

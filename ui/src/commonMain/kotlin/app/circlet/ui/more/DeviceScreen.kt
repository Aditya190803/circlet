package app.circlet.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.DoubleTapAction
import app.circlet.core.LinkState
import app.circlet.core.OnboardingChecks
import app.circlet.core.StrapState
import app.circlet.core.UserSettings
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.Icon
import app.circlet.ui.design.MenuGroup
import app.circlet.ui.design.Palette
import app.circlet.ui.design.ToggleRow
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.QuietButton
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.TextEntry
import app.circlet.ui.design.body
import app.circlet.ui.design.agoWords
import app.circlet.ui.design.stalled
import app.circlet.ui.design.syncProgressLabel
import app.circlet.ui.design.words
import app.circlet.ui.state.StrapAction
import app.circlet.ui.strap.Access
import app.circlet.ui.strap.AccessRows
import kotlin.math.roundToInt
import kotlin.time.Clock

/** WHOOP's Device settings: the paired strap and what keeps it syncing with the app closed. */
@Composable
fun DeviceSettingsScreen(
    strap: StrapState,
    settings: UserSettings,
    checks: OnboardingChecks,
    access: Access,
    busy: StrapAction?,
    actions: MoreActions,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Device settings", onBack = onBack)
        ScreenColumn {
            // A missing permission stops overnight syncing, so it is raised above the strap itself.
            if (!access.ready) BackgroundSync(strap, checks, access)
            if (strap.link == LinkState.UNPAIRED) {
                Card("Strap") {
                    Text(
                        "No strap is paired. Remove it from the official app and from Android Bluetooth settings first, because it only talks to one app at a time.",
                        style = body(14.sp),
                    )
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton("Pair a strap", onClick = actions.pair)
                }
            } else {
                StrapCard(strap, settings, busy, actions)
            }
            if (access.ready) BackgroundSync(strap, checks, access)
            if (strap.link != LinkState.UNPAIRED) ForgetStrap(strap, enabled = busy == null, onForget = actions.forget)
        }
    }
}

@Composable
private fun BackgroundSync(strap: StrapState, checks: OnboardingChecks, access: Access) {
    MenuGroup("Background sync") {
        if (access.ready) {
            ListRow("Working", subtitle = "Stays connected with the app closed and checks in every 15 minutes") {
                Icon(Glyph.Check, Palette.Teal, 20.dp)
            }
        } else {
            Text(
                "Android may pause syncing while the app is closed. Allow these to keep overnight data flowing.",
                style = body(14.sp),
                modifier = Modifier.padding(top = 12.dp),
            )
            AccessRows(access)
        }
        if (strap.link != LinkState.UNPAIRED) {
            Divider()
            ListRow("Strap association", subtitle = "Wakes Circlet when the strap is near", value = if (checks.companionDeviceAssociated) "On" else "Off")
        }
    }
}

@Composable
private fun StrapCard(strap: StrapState, settings: UserSettings, busy: StrapAction?, actions: MoreActions) {
    var renaming by rememberSaveable { mutableStateOf(false) }
    val connected = strap.link == LinkState.CONNECTED
    val idle = connected && busy == null
    Card("Strap") {
        strap.error?.let {
            Text(it.words(), style = body(13.sp, Palette.Warn))
            Spacer(Modifier.height(8.dp))
        }
        StatRow(
            "Name",
            strap.name ?: "Strap",
            note = when (strap.link) {
                LinkState.CONNECTED -> if (strap.onWrist == false) "Connected · off wrist" else "Connected"
                LinkState.CONNECTING, LinkState.RECONNECTING -> "Searching"
                LinkState.DISCONNECTED, LinkState.UNPAIRED -> "Offline"
            },
            onClick = if (idle) ({ renaming = true }) else null,
        )
        Divider()
        StatRow("Battery", strap.batteryPercent?.roundToInt()?.toString(), if (strap.charging == true) "% · charging" else "%")
        Divider()
        StatRow("Last sync", strap.lastSync?.let { agoWords(it, Clock.System.now()) } ?: "Not yet")
        strap.generation?.let {
            Divider()
            StatRow("Model", it.model)
        }
        Spacer(Modifier.height(12.dp))
        val syncing = strap.sync.draining || busy == StrapAction.SYNC
        val syncLabel = when {
            strap.sync.draining -> syncProgressLabel(strap.sync)
            syncing -> "Syncing"
            !connected -> "Reconnect and sync"
            strap.sync.stalled() -> "Retry sync"
            else -> "Sync now"
        }
        PrimaryButton(
            syncLabel,
            enabled = strap.link != LinkState.UNPAIRED && strap.link != LinkState.CONNECTING && busy == null,
            loading = syncing,
            onClick = actions.sync,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Buzz", enabled = idle, glyph = Glyph.Vibrate, modifier = Modifier.weight(1f), onClick = actions.buzz)
            SecondaryButton("Find strap", enabled = idle, glyph = Glyph.Search, modifier = Modifier.weight(1f), onClick = actions.find)
        }
    }
    MenuGroup("On the strap") {
        ToggleRow(
            "Heart rate broadcast", settings.heartRateBroadcast, "Lets gym equipment and bike computers read your heart rate",
            Glyph.Broadcast, enabled = idle || busy == StrapAction.BROADCAST, onChange = actions.setBroadcast,
        )
        Divider()
        val options = listOf(DoubleTapAction.STOP_ALARM, DoubleTapAction.MARK_MOMENT)
        Choice("Double tap", listOf("Stops the alarm", "Marks a moment"), options.indexOf(settings.doubleTap)) { actions.setDoubleTap(options[it]) }
        FindPhoneRow(settings.findPhone, enabled = true, onChange = actions.setFindPhone)
    }
    if (renaming) {
        var name by rememberSaveable { mutableStateOf(strap.name.orEmpty()) }
        Sheet("Rename your strap", onDismiss = { renaming = false }) {
            Text("This is the name the strap advertises over Bluetooth.", style = body(14.sp))
            Spacer(Modifier.height(14.dp))
            TextEntry(name, "Strap name", placeholder = "Strap name") { name = it }
            Spacer(Modifier.height(14.dp))
            PrimaryButton("Save name", enabled = name.isNotBlank() && name.trim() != strap.name) {
                actions.rename(name.trim())
                renaming = false
            }
        }
    }
}

@Composable
private fun ForgetStrap(strap: StrapState, enabled: Boolean, onForget: () -> Unit) {
    var forgetting by rememberSaveable { mutableStateOf(false) }
    QuietButton("Forget this strap", Palette.Danger, enabled = enabled) { forgetting = true }
    if (forgetting) {
        Sheet("Forget ${strap.name ?: "this strap"}?", onDismiss = { forgetting = false }) {
            Text(
                "Circlet stops connecting to it and you will need to pair again. Your recorded history and baseline stay on this phone.",
                style = body(14.sp),
            )
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Forget strap", danger = true) {
                onForget()
                forgetting = false
            }
            QuietButton("Keep it") { forgetting = false }
        }
    }
}

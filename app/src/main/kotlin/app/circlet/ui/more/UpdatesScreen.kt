package app.circlet.ui.more

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.QuietButton
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.Toggle
import app.circlet.ui.design.body
import app.circlet.update.Release
import app.circlet.update.Updater.State

/** The More row's second line. */
fun updateSummary(installed: String, state: State): String = when (state) {
    is State.Available -> "Version $installed · ${state.release.version} is ready to install"
    is State.NeedsPermission -> "Version $installed · ${state.release.version} is ready to install"
    is State.Downloading, is State.Installing -> "Version $installed · updating"
    else -> "Version $installed"
}

@Composable
fun UpdatesScreen(
    installed: String,
    supported: Boolean,
    state: State,
    automatic: Boolean,
    onCheck: () -> Unit,
    onInstall: (Release) -> Unit,
    onAutomatic: (Boolean) -> Unit,
    onAllow: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        DetailHeader("App updates", onBack = onBack)
        ScreenColumn {
            Card("Circlet") {
                StatRow("Installed", installed)
                val latest = when (state) {
                    is State.Available -> state.release.version
                    is State.NeedsPermission -> state.release.version
                    is State.Downloading -> state.release.version
                    is State.Installing -> state.release.version
                    is State.UpToDate -> installed
                    else -> null
                }
                if (latest != null) StatRow("Latest", latest)
                Spacer(Modifier.height(12.dp))
                when {
                    !supported -> Text("This is a test build. Updates are only offered in the release build.", style = body(14.sp, Palette.Dim))
                    else -> UpdateStatus(state, onCheck, onInstall, onAllow)
                }
            }
            if (supported) {
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Check once a day", style = body(15.sp))
                            Text("Offers new versions when you open Circlet.", style = body(13.sp, Palette.Faint))
                        }
                        Toggle(automatic, "Check for updates once a day", onChange = onAutomatic)
                    }
                }
            }
            Text(
                "Circlet asks GitHub for the latest release of the open-source project. Nothing about you, your strap or your data is sent. Android checks that each update is signed by the same key as the app you have.",
                style = body(13.sp, Palette.Faint),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun UpdateStatus(state: State, onCheck: () -> Unit, onInstall: (Release) -> Unit, onAllow: () -> Unit) {
    val format = LocalTimeFormat.current
    when (state) {
        State.Idle -> SecondaryButton("Check for updates", onClick = onCheck)
        State.Checking -> PrimaryButton("Checking", loading = true) {}
        is State.UpToDate -> {
            Text("You have the latest version. Checked at ${format.time(state.checkedAt)}.", style = body(14.sp, Palette.Dim))
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Check again", onClick = onCheck)
        }
        is State.Available -> {
            ReleaseNotes(state.release)
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Update to ${state.release.version}") { onInstall(state.release) }
        }
        is State.NeedsPermission -> {
            Text("Android needs your OK once before Circlet can install updates. Turn on \"Allow from this source\", then come back and the update carries on.", style = body(14.sp, Palette.Dim))
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Allow updates from Circlet", onClick = onAllow)
        }
        is State.Downloading -> PrimaryButton(state.fraction?.let { "Downloading ${(it * 100).toInt()}%" } ?: "Downloading", loading = true) {}
        is State.Installing -> {
            Text("Confirm the install on Android's screen.", style = body(14.sp, Palette.Dim))
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Start again") { onInstall(state.release) }
        }
        is State.Failed -> {
            Text(state.message, style = body(14.sp, Palette.Warn))
            Spacer(Modifier.height(10.dp))
            val release = state.release
            if (release != null) PrimaryButton("Try again") { onInstall(release) }
            else SecondaryButton("Check again", onClick = onCheck)
        }
    }
}

@Composable
private fun ReleaseNotes(release: Release) {
    if (release.notes.isBlank()) return
    Text(
        release.notes,
        style = body(14.sp),
        modifier = Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
    )
}

/** Offered once when Circlet opens and a newer release exists. */
@Composable
fun UpdateSheet(release: Release, onInstall: () -> Unit, onLater: () -> Unit) {
    Sheet("Circlet ${release.version} is available", onDismiss = onLater) {
        ReleaseNotes(release)
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Update now", onClick = onInstall)
        QuietButton("Not now", onClick = onLater)
    }
}

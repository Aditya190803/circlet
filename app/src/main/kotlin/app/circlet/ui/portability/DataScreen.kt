package app.circlet.ui.portability

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.ToggleRow
import app.circlet.ui.design.MenuGroup
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import app.circlet.core.ExportResult
import androidx.health.connect.client.PermissionController
import app.circlet.core.HealthKind
import app.circlet.ui.LocalMessenger
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.QuietButton
import app.circlet.ui.design.Segmented
import app.circlet.ui.design.TimeFormat
import app.circlet.ui.design.body
import app.circlet.ui.design.dateTitle
import app.circlet.ui.state.containerViewModel
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn

/** Health Connect, export, backup and restore, with the privacy line that applies to all of them. */
@Composable
fun DataScreen(onBack: () -> Unit) {
    val vm = containerViewModel { container, _ -> DataViewModel(container.portability, container.settings, container.cloud) }
    val messenger = LocalMessenger.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val timeFormat = LocalTimeFormat.current

    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }

    val health by vm.healthConnect.collectAsState()
    val cloudState by vm.cloud.state.collectAsState()
    val backup by vm.backup.collectAsState()
    val export by vm.export.collectAsState()
    val exporting by vm.exporting.collectAsState()
    var pendingRestore by rememberSaveable { mutableStateOf<String?>(null) }

    // The platform sheet lists each kind of value; whatever is allowed there is what gets written.
    val askHealth = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        vm.setHealthConnect(true)
    }

    val readsHealth by vm.readsHealthConnect.collectAsState(false)
    val askRead = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        if (HEALTH_READ_PERMISSIONS.any { it in granted }) vm.setReadHealthConnect(true)
        else messenger.show("Health Connect did not allow reading.")
    }

    val countSteps by vm.countPhoneSteps.collectAsState(false)
    val askActivity = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setCountPhoneSteps(true) else messenger.show("Step counting needs the physical activity permission.")
    }

    val saveCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        val source = export
        if (source == null || uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val copied = withContext(Dispatchers.IO) { copyDocument(context, source.uri, uri) }
            messenger.show(if (copied) "Saved ${source.displayName}." else "Could not save the export there.")
        }
    }
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) vm.exportCsv(uri.toString())
    }
    val pickFolder =rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (e: SecurityException) {
            messenger.show("Could not keep access to that folder. Choose it again.")
            return@rememberLauncherForActivityResult
        }
        vm.setBackupFolder(uri.toString())
    }
    val pickRestore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) pendingRestore = uri.toString()
    }

    Column(Modifier.fillMaxSize()) {
        DetailHeader("Backup and data", onBack = onBack)
        ScreenColumn {
            if (cloudState.supported) CloudAccountPanel(vm.cloud)
            MenuGroup("Steps and other apps") {
                ToggleRow("Count steps", countSteps, "With this phone's step counter, while it is on you") { on ->
                    if (on) askActivity.launch(Manifest.permission.ACTIVITY_RECOGNITION) else vm.setCountPhoneSteps(false)
                }
                Divider()
                if (health.available) {
                    ToggleRow("Read Health Connect", readsHealth && health.canRead, "Steps, weight and workouts from your other apps, never counted twice") { on ->
                        if (on) askRead.launch(HEALTH_READ_PERMISSIONS) else vm.setReadHealthConnect(false)
                    }
                    Divider()
                    val written = health.granted.sortedBy { it.ordinal }.joinToString(", ") { it.words() }
                    ToggleRow(
                        "Write Health Connect", health.enabled,
                        if (health.enabled && written.isNotEmpty()) "Sharing $written" else "Shares measured values with your other apps, never scores",
                    ) { on -> if (on) askHealth.launch(HEALTH_WRITE_PERMISSIONS) else vm.setHealthConnect(false) }
                } else {
                    ListRow("Health Connect", value = "Not on this phone")
                }
            }

            MenuGroup("Backup to a folder") {
                ToggleRow("Scheduled backup", backup.enabled, "Saves a full copy to a folder you choose") { vm.setBackupEnabled(it) }
                if (backup.enabled) {
                    Divider()
                    ListRow(
                        "Folder", value = if (backup.folderUri == null) "Choose one" else "Chosen",
                        valueColor = if (backup.folderUri == null) Palette.Warn else Palette.Dim,
                        onClick = { pickFolder.launch(null) },
                    )
                    Divider()
                    Spacer(Modifier.height(12.dp))
                    Segmented(
                        options = BACKUP_INTERVAL_LABELS,
                        selected = BACKUP_INTERVALS.indexOf(backup.interval),
                        onSelect = { vm.setBackupInterval(BACKUP_INTERVALS[it]) },
                    )
                    Spacer(Modifier.height(12.dp))
                    Divider()
                    ListRow("Last backup", value = lastBackupText(backup.lastBackup, timeFormat))
                }
            }

            MenuGroup("Files") {
                val made = export
                if (made == null) {
                    ListRow(
                        if (exporting) "Preparing the copy" else "Full copy", Glyph.Export, "Everything in Circlet, in one file you can restore",
                        enabled = !exporting, onClick = { vm.export() },
                    )
                } else {
                    ListRow(
                        "Save the full copy", Glyph.Export, "Ready · ${"%,d".format(maxOf(1L, made.byteCount / 1024))} KB",
                        onClick = { saveCopy.launch(made.displayName) },
                    )
                }
                Divider()
                ListRow("Spreadsheet", Glyph.Document, "Days, workouts and 30 days of heart rate as CSV", onClick = { saveCsv.launch("circlet-csv.zip") })
                Divider()
                ListRow("Restore from a file", Glyph.Import, "Replaces the history on this phone", onClick = { pickRestore.launch(arrayOf("*/*")) })
            }
            Text(
                "Your history lives on this phone. It leaves only through a backup you turn on or a file you save.",
                style = body(13.sp, Palette.Faint),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }

    pendingRestore?.let { file ->
        Sheet("Replace your history?", onDismiss = { pendingRestore = null }) {
            Text(
                "Everything in Circlet on this phone is replaced with the data in this file" +
                    (if (cloudState.signedIn) ", and your cloud backup follows it." else ".") + " This cannot be undone.",
                style = body(14.sp),
            )
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Replace data on this phone", danger = true) {
                vm.restore(file)
                pendingRestore = null
            }
            QuietButton("Keep what I have") { pendingRestore = null }
        }
    }
}

/** The write permissions the data module declares, one per kind of value Circlet exports. */
private val HEALTH_WRITE_PERMISSIONS = setOf(
    "android.permission.health.WRITE_SLEEP",
    "android.permission.health.WRITE_RESTING_HEART_RATE",
    "android.permission.health.WRITE_HEART_RATE_VARIABILITY",
    "android.permission.health.WRITE_RESPIRATORY_RATE",
    "android.permission.health.WRITE_ACTIVE_CALORIES_BURNED",
    "android.permission.health.WRITE_EXERCISE",
    "android.permission.health.WRITE_STEPS",
)

/** What Circlet can bring in. Reading in the background keeps steps current while the app is closed. */
private val HEALTH_READ_PERMISSIONS = setOf(
    "android.permission.health.READ_STEPS",
    "android.permission.health.READ_WEIGHT",
    "android.permission.health.READ_EXERCISE",
    "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND",
)

private fun HealthKind.words(): String = name.replace('_', ' ').lowercase()

private fun lastBackupText(instant: Instant?, format: TimeFormat): String {
    if (instant == null) return "Never"
    val day = instant.toLocalDateTime(format.zone).date
    return dateTitle(day, Clock.System.todayIn(format.zone)) + " " + format.time(instant)
}

/** Copies the exported file to a location the user chose. Returns false when either side cannot be opened. */
private fun copyDocument(context: Context, from: String, to: Uri): Boolean {
    val resolver = context.contentResolver
    return try {
        val input = resolver.openInputStream(Uri.parse(from)) ?: return false
        input.use { source ->
            val output = resolver.openOutputStream(to) ?: return false
            output.use { sink -> source.copyTo(sink) }
        }
        true
    } catch (e: IOException) {
        false
    }
}

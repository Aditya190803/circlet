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
import app.circlet.ui.design.Card
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.QuietButton
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.Segmented
import app.circlet.ui.design.Space
import app.circlet.ui.design.TimeFormat
import app.circlet.ui.design.Toggle
import app.circlet.ui.design.body
import app.circlet.ui.design.dateTitle
import app.circlet.ui.design.label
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
        DetailHeader("Data", onBack = onBack)
        ScreenColumn {
            if (cloudState.supported) CloudAccountPanel(vm.cloud)
            Card("Steps") {
                Text(
                    "Steps come from this phone's step counter, only while the phone is with you. " +
                        "Without it the step count stays empty.",
                    style = body(14.sp, Palette.Dim),
                )
                Spacer(Modifier.height(Space.sm))
                Toggle(
                    checked = countSteps,
                    description = "Count steps with this phone",
                ) { on -> if (on) askActivity.launch(Manifest.permission.ACTIVITY_RECOGNITION) else vm.setCountPhoneSteps(false) }
            }

            Card("Health Connect") {
                Text(
                    when {
                        !health.available -> "Health Connect is not installed on this phone."
                        health.enabled -> "Circlet writes measured values to Health Connect."
                        else -> "Off. Circlet does not write to Health Connect."
                    },
                    style = body(14.sp, Palette.Dim),
                )
                Spacer(Modifier.height(Space.sm))
                Toggle(
                    checked = health.enabled,
                    description = "Write measured values to Health Connect",
                    enabled = health.available,
                ) { on -> if (on) askHealth.launch(HEALTH_WRITE_PERMISSIONS) else vm.setHealthConnect(false) }
                Spacer(Modifier.height(Space.sm))
                Text("Written", style = label(12.sp, Palette.Dim))
                Text(
                    if (health.granted.isEmpty()) {
                        "Nothing yet"
                    } else {
                        health.granted.sortedBy { it.ordinal }.joinToString(", ") { it.words() }
                    },
                    style = label(13.sp, Palette.White),
                )
                Spacer(Modifier.height(Space.sm))
                Text(
                    "Only measured values are exported, never scores.",
                    style = body(12.sp, Palette.Faint),
                )
            }

            Card("Export") {
                Text(
                    "Makes one file with everything in Circlet. The file is made on this phone and " +
                        "leaves it only when you save a copy.",
                    style = body(14.sp, Palette.Dim),
                )
                Spacer(Modifier.height(Space.sm))
                val made = export
                if (made != null) {
                    ListRow(
                        title = made.displayName,
                        subtitle = "${"%,d".format(maxOf(1L, made.byteCount / 1024))} KB",
                    )
                    Spacer(Modifier.height(Space.sm))
                    SecondaryButton("Save a copy") { saveCopy.launch(made.displayName) }
                    Spacer(Modifier.height(Space.sm))
                }
                SecondaryButton("Create export", enabled = !exporting) { vm.export() }
                Spacer(Modifier.height(Space.sm))
                Text(
                    "Days, workouts and the last 30 days of heart rate as spreadsheet files in one zip.",
                    style = body(14.sp, Palette.Dim),
                )
                Spacer(Modifier.height(Space.sm))
                SecondaryButton("Export CSV") { saveCsv.launch("circlet-csv.zip") }
            }

            Card("Backup") {
                Toggle(
                    checked = backup.enabled,
                    description = "Scheduled backup to a folder",
                ) { vm.setBackupEnabled(it) }
                Spacer(Modifier.height(Space.sm))
                ListRow(
                    title = "Folder",
                    value = if (backup.folderUri == null) "Not chosen" else "Chosen",
                    onClick = { pickFolder.launch(null) },
                )
                Spacer(Modifier.height(Space.sm))
                Text("How often", style = label(12.sp, Palette.Dim))
                Spacer(Modifier.height(Space.sm))
                Segmented(
                    options = BACKUP_INTERVAL_LABELS,
                    selected = BACKUP_INTERVALS.indexOf(backup.interval),
                    onSelect = { vm.setBackupInterval(BACKUP_INTERVALS[it]) },
                )
                Spacer(Modifier.height(Space.sm))
                ListRow(
                    title = "Last backup",
                    value = lastBackupText(backup.lastBackup, timeFormat),
                )
            }

            Card("Restore") {
                val pending = pendingRestore
                if (pending == null) {
                    Text(
                        "Restore a file made by Circlet's export or backup.",
                        style = body(14.sp, Palette.Dim),
                    )
                    Spacer(Modifier.height(Space.sm))
                    SecondaryButton("Choose a file") { pickRestore.launch(arrayOf("*/*")) }
                } else {
                    Text(
                        "Restoring replaces your current history with the data in this file. " +
                            "The replacement will also sync to your Firebase account.",
                        style = body(14.sp, Palette.Dim),
                    )
                    Spacer(Modifier.height(Space.sm))
                    PrimaryButton("Replace data on this phone", danger = true) {
                        vm.restore(pending)
                        pendingRestore = null
                    }
                    Spacer(Modifier.height(Space.xs))
                    QuietButton("Cancel") { pendingRestore = null }
                }
            }

            Card("Privacy") {
                Text(
                    "Your history is kept on this phone. When you connect Firebase, a compressed copy is backed up over HTTPS to your personal account. Export files are created only when you ask for them.",
                    style = body(13.sp, Palette.Faint),
                )
            }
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

private fun HealthKind.words(): String = name.replace('_', ' ')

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

package app.circlet.ui.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.circlet.ui.LocalAppContainer
import app.circlet.core.AddedNap
import app.circlet.core.DaySummary
import app.circlet.core.Outcome
import app.circlet.core.SleepEdit
import app.circlet.core.rejectedNap
import app.circlet.core.rejectedSleepWindow
import app.circlet.ui.LocalMessenger
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.QuietButton
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.SmallButton
import app.circlet.ui.design.Space
import app.circlet.ui.design.TileRow
import app.circlet.ui.design.body
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.label
import app.circlet.ui.design.minutesWords
import app.circlet.ui.design.words
import app.circlet.ui.workout.TimeStepper
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Saves a correction for [date] and tells the user when it is refused. */
@Composable
private fun rememberSleepEditSaver(date: LocalDate): (SleepEdit) -> Unit {
    val container = LocalAppContainer.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    return { edit ->
        scope.launch {
            when (val result = container.metrics.saveSleepEdit(date, edit)) {
                is Outcome.Ok -> Unit
                is Outcome.Err -> messenger.show(result.error.words())
            }
        }
    }
}

@Composable
private fun rememberSleepEdit(date: LocalDate): SleepEdit? {
    val container = LocalAppContainer.current
    val flow = remember(date) { container.metrics.observeSleepEdit(date) }
    val edit by flow.collectAsStateWithLifecycle(null)
    return edit
}

/** Which sleep sheet is open. Hoisted so the header's edit button and the empty night's ADD SLEEP open the same one. */
@Stable
class SleepEditor {
    var editing by mutableStateOf(false)
    var removing by mutableStateOf(false)
}

/** The sheets [editor] opens: edit or add the night, remove it, or bring back the detected one. */
@Composable
fun SleepEditSheets(editor: SleepEditor, day: DaySummary, date: LocalDate) {
    val edit = rememberSleepEdit(date)
    val save = rememberSleepEditSaver(date)
    val format = LocalTimeFormat.current
    val sleep = day.sleep.value

    if (editor.editing) {
        val now = remember { Clock.System.now() }
        val initial = remember { suggestedSleepWindow(date, format.zone, now, sleep) }
        var bed by remember { mutableStateOf(initial.first) }
        var wake by remember { mutableStateOf(initial.second) }
        val problem = rejectedSleepWindow(bed, wake, now)
        Sheet(title = if (sleep != null) "Edit sleep" else "Add sleep", onDismiss = { editor.editing = false }) {
            TimeStepper("Bed", bed, null, format) { bed = it }
            Spacer(Modifier.height(Space.md))
            TimeStepper("Wake", wake, bed, format) { wake = it }
            Spacer(Modifier.height(Space.md))
            if (problem == null) {
                Text("In bed  ${minutesWords((wake - bed).inWholeMinutes)}", style = label(12.sp, Palette.Dim))
            } else {
                Text(problem, style = body(14.sp, Palette.Warn))
            }
            Spacer(Modifier.height(Space.md))
            PrimaryButton("Save", enabled = problem == null) {
                editor.editing = false
                save(edit.withWindow(bed, wake))
            }
            if (edit.changesMain) {
                QuietButton("Use detected sleep") {
                    editor.editing = false
                    save(edit.withDetectedMain())
                }
            }
            if (sleep != null) {
                QuietButton("Remove sleep", Palette.Danger) {
                    editor.editing = false
                    editor.removing = true
                }
            }
        }
    }

    if (editor.removing) {
        Sheet(title = "Remove this sleep?", onDismiss = { editor.removing = false }) {
            Text(
                "This night will count as no sleep. Recovery and the other figures worked out from it are scored again without it. You can bring the detected sleep back later.",
                style = body(14.sp, Palette.Dim),
            )
            Spacer(Modifier.height(Space.md))
            PrimaryButton("Remove sleep", danger = true) {
                editor.removing = false
                save(edit.withMainRemoved())
            }
            Spacer(Modifier.height(Space.xs))
            SecondaryButton("Keep sleep") { editor.removing = false }
        }
    }
}

/** Brings back the detected night after the user changed or removed it. Draws nothing when there is nothing to restore. */
@Composable
fun RestoreSleepButton(date: LocalDate) {
    val edit = rememberSleepEdit(date)
    val save = rememberSleepEditSaver(date)
    if (edit.changesMain) QuietButton("Use detected sleep") { save(edit.withDetectedMain()) }
}

/**
 * The day's naps: detected ones with REJECT, ones the user added with REMOVE, rejected ones with KEEP,
 * and ADD NAP for a nap the strap missed.
 */
@Composable
fun NapsCard(day: DaySummary, date: LocalDate) {
    val format = LocalTimeFormat.current
    val edit = rememberSleepEdit(date)
    val save = rememberSleepEditSaver(date)
    val rows = napRows(day.naps, edit)
    var adding by remember(date) { mutableStateOf(false) }
    Card("Naps") {
        if (rows.isEmpty) Text("No naps on this day.", style = body(13.sp, Palette.Faint))
        var shown = 0
        rows.detected.forEach { nap ->
            if (shown++ > 0) Divider()
            NapRow(
                content = { TileRow(nap.timeAsleep.hoursMinutes(), Palette.Sleep, "Nap", format.range(nap.start, nap.end)) },
                action = "Reject",
            ) { save(edit.withNap(nap.start, counted = false)) }
        }
        rows.added.forEach { nap ->
            if (shown++ > 0) Divider()
            NapRow(
                content = { TileRow((nap.end - nap.start).hoursMinutes(), Palette.Sleep, "Nap", "${format.time(nap.start)} · added") },
                action = "Remove",
            ) { save(edit.withoutAddedNap(nap)) }
        }
        rows.rejected.forEach { start ->
            if (shown++ > 0) Divider()
            NapRow(
                content = { TileRow(null, Palette.Sleep, "Nap", "${format.time(start)} · not counted") },
                action = "Keep",
            ) { save(edit.withNap(start, counted = true)) }
        }
        if (rows.rejected.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text("Rejected naps are left out of your sleep totals and sleep debt.", style = body(12.sp, Palette.Faint))
        }
        Spacer(Modifier.height(Space.sm))
        SecondaryButton("Add nap", glyph = Glyph.Plus) { adding = true }
    }
    if (adding) {
        AddNapSheet(date, edit, day.sleep.value?.let { it.start to it.end }, onDismiss = { adding = false }) { nap ->
            adding = false
            save(edit.withAddedNap(nap))
        }
    }
}

/** Start and end steppers for a nap the strap did not find. */
@Composable
private fun AddNapSheet(
    date: LocalDate,
    edit: SleepEdit?,
    night: Pair<Instant, Instant>?,
    onDismiss: () -> Unit,
    onSave: (AddedNap) -> Unit,
) {
    val format = LocalTimeFormat.current
    val now = remember { Clock.System.now() }
    val initial = remember { suggestedNapWindow(date, format.zone, now) }
    var start by remember { mutableStateOf(initial.first) }
    var end by remember { mutableStateOf(initial.second) }
    val problem = rejectedNap(start, end, now, edit?.addedNaps.orEmpty(), night)
    Sheet(title = "Add nap", onDismiss = onDismiss) {
        Text(
            "For a nap the strap did not pick up. It counts toward your sleep and lowers tonight’s target.",
            style = body(13.sp, Palette.Dim),
        )
        Spacer(Modifier.height(Space.md))
        TimeStepper("Fell asleep", start, null, format) { start = it }
        Spacer(Modifier.height(Space.md))
        TimeStepper("Woke up", end, start, format) { end = it }
        Spacer(Modifier.height(Space.md))
        if (problem == null) {
            Text("Nap  ${minutesWords((end - start).inWholeMinutes)}", style = label(12.sp, Palette.Dim))
        } else {
            Text(problem, style = body(14.sp, Palette.Warn))
        }
        Spacer(Modifier.height(Space.md))
        PrimaryButton("Save nap", enabled = problem == null) { onSave(AddedNap(start, end)) }
    }
}

@Composable
private fun NapRow(content: @Composable () -> Unit, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { content() }
        Box(Modifier.padding(start = Space.sm)) { SmallButton(action, onClick = onAction) }
    }
}

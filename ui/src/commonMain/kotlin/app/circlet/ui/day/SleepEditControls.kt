package app.circlet.ui.day

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
import app.circlet.ui.design.springGentle
import app.circlet.ui.design.words
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Saves a correction for [date]: a firm tick once it is stored, a refusal buzz and a message when it is not. */
@Composable
private fun rememberSleepEditSaver(date: LocalDate): (SleepEdit) -> Unit {
    val container = LocalAppContainer.current
    val messenger = LocalMessenger.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    return { edit ->
        scope.launch {
            when (val result = container.metrics.saveSleepEdit(date, edit)) {
                is Outcome.Ok -> haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                is Outcome.Err -> {
                    haptics.performHapticFeedback(HapticFeedbackType.Reject)
                    messenger.show(result.error.words())
                }
            }
        }
    }
}

/**
 * Why the window cannot be saved. It slides open with a short shake and a refusal buzz when the
 * window first goes wrong, and folds away when it is fixed.
 */
@Composable
private fun ProblemNote(problem: String?) {
    val haptics = LocalHapticFeedback.current
    val shake = remember { Animatable(0f) }
    val last = remember { arrayOfNulls<String>(1) }
    if (problem != null) last[0] = problem
    LaunchedEffect(problem != null) {
        if (problem == null) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.Reject)
        shake.animateTo(
            0f,
            keyframes {
                durationMillis = 300
                7f at 40
                -6f at 100
                4f at 160
                -2f at 220
            },
        )
    }
    AnimatedVisibility(
        visible = problem != null,
        enter = expandVertically(springGentle()) + fadeIn(tween(160)),
        exit = shrinkVertically(tween(180)) + fadeOut(tween(120)),
    ) {
        Text(
            (problem ?: last[0]).orEmpty(),
            style = body(14.sp, Palette.Warn),
            modifier = Modifier
                .padding(top = Space.sm)
                .graphicsLayer { translationX = shake.value.dp.toPx() },
        )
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

/**
 * The sheets [editor] opens: edit or add the night, remove it, or bring back the detected one.
 * [previous] is the day before, whose evening heart rate the night's timeline draws.
 */
@Composable
fun SleepEditSheets(editor: SleepEditor, day: DaySummary, date: LocalDate, previous: DaySummary? = null) {
    val edit = rememberSleepEdit(date)
    val save = rememberSleepEditSaver(date)
    val format = LocalTimeFormat.current
    val sleep = day.sleep.value

    if (editor.editing) {
        val now = remember { Clock.System.now() }
        val initial = remember { suggestedSleepWindow(date, format.zone, now, sleep) }
        var window by remember { mutableStateOf(initial) }
        val span = remember { nightSpan(date, format.zone, now, initial) }
        val heartRate = remember(span, format.zone, previous, day) { heartRateAcross(span, format.zone, listOfNotNull(previous, day)) }
        val (bed, wake) = window
        val problem = rejectedSleepWindow(bed, wake, now)
        Sheet(title = if (sleep != null) "Edit sleep" else "Add sleep", onDismiss = { editor.editing = false }) {
            Text(
                "Drag the handles to when you fell asleep and woke up. The line behind them is your heart rate.",
                style = body(13.sp, Palette.Dim),
            )
            Spacer(Modifier.height(Space.md))
            WindowTimeline(span, window, heartRate, Palette.Sleep, "FELL ASLEEP", "WOKE UP") { window = it }
            ProblemNote(problem)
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
    var changing by remember(date) { mutableStateOf<AddedNap?>(null) }
    Card("Naps", modifier = Modifier.animateContentSize(springGentle())) {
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
                content = {
                    TileRow((nap.end - nap.start).hoursMinutes(), Palette.Sleep, "Nap", "${format.time(nap.start)} · added") { changing = nap }
                },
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
    val night = day.sleep.value?.let { it.start to it.end }
    if (adding) {
        NapSheet(date, day, edit, night, null, onDismiss = { adding = false }) { nap ->
            adding = false
            save(edit.withAddedNap(nap))
        }
    }
    changing?.let { old ->
        NapSheet(date, day, edit.withoutAddedNap(old), night, old, onDismiss = { changing = null }) { nap ->
            changing = null
            save(edit.withoutAddedNap(old).withAddedNap(nap))
        }
    }
}

/** A nap the strap did not find, set on a timeline: a new one, or [old] to change. */
@Composable
private fun NapSheet(
    date: LocalDate,
    day: DaySummary,
    edit: SleepEdit?,
    night: Pair<Instant, Instant>?,
    old: AddedNap?,
    onDismiss: () -> Unit,
    onSave: (AddedNap) -> Unit,
) {
    val format = LocalTimeFormat.current
    val now = remember { Clock.System.now() }
    val initial = remember { old?.let { it.start to it.end } ?: suggestedNapWindow(date, format.zone, now) }
    var window by remember { mutableStateOf(initial) }
    val span = remember { napSpan(date, format.zone, now, initial) }
    val heartRate = remember(span, format.zone, day) { heartRateAcross(span, format.zone, listOf(day)) }
    val problem = rejectedNap(window.first, window.second, now, edit?.addedNaps.orEmpty(), night)
    Sheet(title = if (old == null) "Add nap" else "Edit nap", onDismiss = onDismiss) {
        Text(
            "For a nap the strap did not pick up. It counts toward your sleep and lowers tonight’s target.",
            style = body(13.sp, Palette.Dim),
        )
        Spacer(Modifier.height(Space.md))
        WindowTimeline(span, window, heartRate, Palette.Sleep, "FELL ASLEEP", "WOKE UP") { window = it }
        ProblemNote(problem)
        Spacer(Modifier.height(Space.md))
        PrimaryButton(if (old == null) "Save nap" else "Save", enabled = problem == null) { onSave(AddedNap(window.first, window.second)) }
    }
}

@Composable
private fun NapRow(content: @Composable () -> Unit, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { content() }
        Box(Modifier.padding(start = Space.sm)) { SmallButton(action, onClick = onAction) }
    }
}

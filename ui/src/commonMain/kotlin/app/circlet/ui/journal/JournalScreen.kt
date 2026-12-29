package app.circlet.ui.journal

import app.circlet.ui.design.format
import app.circlet.ui.design.pressable
import app.circlet.ui.design.number
import app.circlet.ui.design.DaySheet
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.JournalTag
import app.circlet.ui.LocalMessenger
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.EmptyState
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.IconButton
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.QuietButton
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.TextEntry
import app.circlet.ui.design.body
import app.circlet.ui.design.dateTitle
import app.circlet.ui.design.label
import app.circlet.ui.state.containerViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import app.circlet.ui.design.Icon
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.caps
import app.circlet.ui.design.title
import app.circlet.ui.design.DatePattern
import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.todayIn

private val DateSaver = Saver<LocalDate, String>(save = { it.toString() }, restore = { LocalDate.parse(it) })

/** One day's tags, note and tag management. [date] is the day shown first; the user can step back from today. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JournalScreen(date: LocalDate, onBack: () -> Unit, onOpenInsights: () -> Unit) {
    val today = Clock.System.todayIn(LocalTimeFormat.current.zone)
    var shown by rememberSaveable(date, stateSaver = DateSaver) { mutableStateOf(clampToToday(date, today)) }
    val vm = containerViewModel { container, _ -> JournalViewModel(container.journal, container.records) }
    val messenger = LocalMessenger.current

    LaunchedEffect(shown) { vm.open(shown) }
    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }

    val tags by vm.tags.collectAsState()
    val day by vm.day.collectAsState()
    val noteDraft by vm.noteDraft.collectAsState()
    val dayBefore by vm.dayBefore.collectAsState()
    val amounts by vm.amounts.collectAsState()
    val logged by vm.logged.collectAsState()
    var browsing by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    LifecycleStopEffect(vm::saveNote)
    var managing by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.JournalSky),
    ) {
        DetailHeader(
            "Journal", onBack = onBack,
            action = { IconButton(Glyph.Edit, "Manage tags") { managing = true } },
        )
        ScreenColumn {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                IconButton(Glyph.ChevronLeft, "Previous day") { shown = shiftDay(shown, -1, today) }
                Text(
                    dateTitle(shown, today).uppercase(), style = caps(11.sp), textAlign = TextAlign.Center,
                    modifier = Modifier
                        .width(140.dp)
                        .clip(Shapes.chip)
                        .pressable(role = Role.Button, onClickLabel = "Pick a day") { picking = true }
                        .padding(vertical = 12.dp),
                )
                IconButton(Glyph.ChevronRight, "Next day", tint = if (shown < today) Palette.White else Palette.Ghost, enabled = shown < today) {
                    shown = shiftDay(shown, 1, today)
                }
            }
            JournalWeek(shown, today, logged) { shown = it }
            Text(
                "What happened on ${DatePattern("MMMM d").format(shown)}?",
                style = title(17.sp),
                modifier = Modifier.padding(top = 6.dp),
            )
            val current = day
            if (current == null) {
                Skeleton()
                Skeleton()
            } else {
                Text("BEHAVIOURS", style = caps(10.sp, Palette.Dim), modifier = Modifier.padding(top = 14.dp))
                if (current.tagIds.isEmpty() && dayBefore.isNotEmpty()) {
                    SecondaryButton("Same as the day before", glyph = Glyph.Document, onClick = vm::copyDayBefore)
                }
                if (tags.isEmpty()) {
                    EmptyState(Glyph.Journal, "No behaviours yet", "Add one to log what shaped the day.")
                }
                tags.forEach { tag ->
                    val on = tag.id in current.tagIds
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(Shapes.chip)
                            .background(Palette.Veil)
                            .toggleable(value = on, role = Role.Checkbox) { vm.toggle(tag.id) }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(tag.name, style = label(14.sp, Palette.White), modifier = Modifier.weight(1f))
                        if (on) {
                            val amount = amounts[tag.id] ?: 1
                            Stepper(tag.name, amount) { vm.setAmount(tag.id, it) }
                            Spacer(Modifier.width(10.dp))
                        }
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(Shapes.bar)
                                .background(if (on) Palette.White else Palette.Veil),
                            contentAlignment = Alignment.Center,
                        ) { if (on) Icon(Glyph.Check, Palette.BgBottom, 15.dp) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                SecondaryButton("Add behaviours", glyph = Glyph.Plus) { browsing = true }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(Shapes.card)
                        .background(Palette.Veil)
                        .padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Glyph.Edit, Palette.White, 20.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Add a note", style = title(15.sp))
                    }
                    Spacer(Modifier.height(10.dp))
                    TextEntry(
                        value = noteDraft,
                        description = "Note for this day",
                        placeholder = "How did the day go?",
                        maxLength = MAX_NOTE,
                        lines = 3,
                        onChange = vm::onNoteChange,
                    )
                    Text(
                        if (noteDraft.trim() == current.savedNote) (if (current.savedNote.isEmpty()) "Saves as you type" else "Saved") else "Saving…",
                        style = label(11.sp, Palette.Faint), modifier = Modifier.padding(top = 6.dp),
                    )
                }
                SecondaryButton("Behaviour insights", glyph = Glyph.Bulb, onClick = onOpenInsights)
            }
        }
    }

    if (picking) DaySheet("Pick a day", shown, today, onDismiss = { picking = false }) { shown = it; picking = false }
    if (browsing) BehaviourSheet(tags, vm::addTag, onDismiss = { browsing = false })
    if (managing) {
        TagManager(
            tags = tags,
            onAdd = vm::addTag,
            onRemove = vm::removeTag,
            onDismiss = { managing = false },
        )
    }
}

/** Runs [onStop] when the screen is left or the app goes to the background, so nothing typed is lost. */
@Composable
private fun LifecycleStopEffect(onStop: () -> Unit) {
    LifecycleStartEffect(Unit) { onStopOrDispose { onStop() } }
}

/** How many: a minus, the count, a plus. */
@Composable
internal fun Stepper(name: String, amount: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(Glyph.Minus, "One less $name", if (amount > 1) Palette.White else Palette.Ghost, enabled = amount > 1) { onChange(amount - 1) }
        Text("$amount", style = number(17.sp), textAlign = TextAlign.Center, modifier = Modifier.width(24.dp))
        IconButton(Glyph.Plus, "One more $name", if (amount < MOST) Palette.White else Palette.Ghost, enabled = amount < MOST) { onChange(amount + 1) }
    }
}

@Composable
internal fun TagManager(
    tags: List<JournalTag>,
    onAdd: (String) -> Unit,
    onRemove: (JournalTag) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    var pendingRemoval by remember { mutableStateOf<JournalTag?>(null) }

    Sheet(title = "Tags", onDismiss = onDismiss) {
        tags.forEach { tag ->
            val removable = tag.canRemove()
            ListRow(
                title = tag.name,
                subtitle = if (tag.builtIn) "Built in" else "Custom",
                trailing = if (removable) {
                    @Composable { RemoveTagButton(tag) { pendingRemoval = tag } }
                } else {
                    null
                },
            )
        }

        val removing = pendingRemoval
        if (removing != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Remove ${removing.name}? It is taken off every day it is on.",
                style = body(14.sp, Palette.Dim),
            )
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Remove tag", danger = true) {
                onRemove(removing)
                pendingRemoval = null
            }
            QuietButton("Keep tag") { pendingRemoval = null }
        }

        Spacer(Modifier.height(16.dp))
        Text("Add a tag", style = label(12.sp, Palette.Dim))
        Spacer(Modifier.height(8.dp))
        TextEntry(
            value = newName,
            description = "New tag name",
            placeholder = "New tag",
            maxLength = MAX_TAG_NAME,
            onChange = { newName = it },
        )
        val problem = if (newName.isBlank()) null else tagNameProblem(newName, tags)
        if (problem != null) {
            Text(problem, style = body(12.sp, Palette.Warn), modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(10.dp))
        PrimaryButton("Add tag", enabled = newName.isNotBlank() && problem == null) {
            onAdd(newName)
            newName = ""
        }
    }
}

@Composable
private fun RemoveTagButton(tag: JournalTag, onRequest: () -> Unit) {
    IconButton(
        glyph = Glyph.Trash,
        description = "Remove ${tag.name}",
        tint = Palette.Danger,
        onClick = onRequest,
    )
}


package app.circlet.ui.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import app.circlet.ui.design.Card
import app.circlet.ui.design.Chip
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import app.circlet.ui.design.Icon
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.caps
import app.circlet.ui.design.title
import java.time.format.DateTimeFormatter
import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.todayIn

private val DateSaver = Saver<LocalDate, String>(save = { it.toString() }, restore = { LocalDate.parse(it) })

/** One day's tags, note and tag management. [date] is the day shown first; the user can step back from today. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JournalScreen(date: LocalDate, onBack: () -> Unit, onOpenInsights: () -> Unit) {
    val today = Clock.System.todayIn(LocalTimeFormat.current.zone)
    var shown by rememberSaveable(date, stateSaver = DateSaver) { mutableStateOf(clampToToday(date, today)) }
    val vm = containerViewModel { container, _ -> JournalViewModel(container.journal) }
    val messenger = LocalMessenger.current

    LaunchedEffect(shown) { vm.open(shown) }
    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }

    val tags by vm.tags.collectAsState()
    val day by vm.day.collectAsState()
    val noteDraft by vm.noteDraft.collectAsState()
    var managing by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(JournalSky),
    ) {
        DetailHeader(
            "Journal", onBack = onBack,
            action = { IconButton(Glyph.Edit, "Manage tags") { managing = true } },
        )
        ScreenColumn {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                IconButton(Glyph.ChevronLeft, "Previous day") { shown = shiftDay(shown, -1, today) }
                Text(dateTitle(shown, today).uppercase(), style = caps(11.sp), textAlign = TextAlign.Center, modifier = Modifier.width(140.dp))
                IconButton(Glyph.ChevronRight, "Next day", tint = if (shown < today) Palette.White else Palette.Ghost, enabled = shown < today) {
                    shown = shiftDay(shown, 1, today)
                }
            }
            Text(
                "What happened on ${shown.toJavaLocalDate().format(DateTimeFormatter.ofPattern("MMMM d"))}?",
                style = title(17.sp),
                modifier = Modifier.padding(top = 6.dp),
            )
            val current = day
            if (current == null) {
                Skeleton()
                Skeleton()
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(Shapes.card)
                        .background(Color(0x1FFFFFFF))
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
                        onChange = vm::onNoteChange,
                    )
                    val dirty = noteDraft.trim() != current.savedNote
                    if (dirty) {
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton("Save note") { vm.saveNote() }
                    }
                }
                Text("BEHAVIORS", style = caps(10.sp, Palette.Dim), modifier = Modifier.padding(top = 14.dp))
                if (tags.isEmpty()) {
                    EmptyState(Glyph.Journal, "No behaviors yet", "Add one to log what shaped the day.")
                }
                tags.forEach { tag ->
                    val on = tag.id in current.tagIds
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(Shapes.chip)
                            .background(Color(0x12FFFFFF))
                            .toggleable(value = on, role = Role.Checkbox) { vm.toggle(tag.id) }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(tag.name, style = label(13.sp, Palette.White), modifier = Modifier.weight(1f))
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(Shapes.bar)
                                .background(if (on) Palette.White else Color(0x1AFFFFFF)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Glyph.Check, if (on) Palette.BgBottom else Palette.White, 15.dp) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                SecondaryButton("Behavior insights", glyph = Glyph.Bulb, onClick = onOpenInsights)
            }
        }
    }

    if (managing) {
        TagManager(
            tags = tags,
            onAdd = vm::addTag,
            onRemove = vm::removeTag,
            onDismiss = { managing = false },
        )
    }
}

@Composable
private fun TagManager(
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

/** WHOOP's journal sky: warm sand at the top fading into the app's night blue. */
private val JournalSky = Brush.verticalGradient(
    0f to Color(0xFFC8AC8B), 0.1f to Color(0xFFC2A888), 0.2f to Color(0xFF999083), 0.27f to Color(0xFF6C6D69),
    0.34f to Color(0xFF4B565C), 0.42f to Color(0xFF2E414F), 0.55f to Color(0xFF1E2A31), 0.75f to Palette.BgBottom,
)

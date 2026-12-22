package app.circlet.ui.journal

import androidx.compose.ui.semantics.contentDescription
import app.circlet.ui.design.label
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.narrowDay
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.BEHAVIOUR_LIBRARY
import app.circlet.core.JournalTag
import app.circlet.core.behaviourId
import app.circlet.ui.design.Chip
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.TextEntry
import app.circlet.ui.design.barDay
import app.circlet.ui.design.body
import app.circlet.ui.design.caps
import app.circlet.ui.design.pressable
import app.circlet.ui.trends.currentWeekStart
import kotlinx.coroutines.flow.map
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Every behaviour that can be added, by group, with a search. One already in the journal is shown ticked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BehaviourSheet(tags: List<JournalTag>, onAdd: (JournalTag) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val have = tags.map { it.name.lowercase() }.toSet()
    Sheet("Add behaviours", onDismiss) {
        TextEntry(query, "Search behaviours", placeholder = "Search") { query = it }
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            for ((group, names) in BEHAVIOUR_LIBRARY) {
                val shown = names.filter { it.contains(query.trim(), ignoreCase = true) }
                if (shown.isEmpty()) continue
                Text(group.uppercase(), style = caps(10.sp, Palette.Dim), modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (name in shown) {
                        val added = name.lowercase() in have
                        Chip(name, added, enabled = !added) { onAdd(JournalTag(behaviourId(name), name, builtIn = false)) }
                    }
                }
            }
            Text(
                "Can't find one? Add your own from the pencil at the top of the journal.",
                style = body(12.sp, Palette.Faint), modifier = Modifier.padding(vertical = 16.dp),
            )
        }
    }
}

/** The week around [shown]: which days are logged, and a tap to move to one. */
@Composable
internal fun JournalWeek(shown: LocalDate, today: LocalDate, logged: Set<LocalDate>, onPick: (LocalDate) -> Unit) {
    val monday = currentWeekStart(shown)
    Row(Modifier.fillMaxWidth()) {
        for (offset in 0..6) {
            val date = monday.plus(offset, DateTimeUnit.DAY)
            val open = date <= today
            val done = date in logged
            Column(
                Modifier
                    .weight(1f)
                    .clip(Shapes.chip)
                    .background(if (date == shown) Palette.Veil else Color.Transparent)
                    .pressable(enabled = open, role = Role.Button, onClickLabel = "Open ${date.barDay()}") { onPick(date) }
                    .semantics { contentDescription = "${date.barDay()}, ${if (done) "logged" else "not logged"}" }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(date.narrowDay(), style = label(11.sp, if (open) Palette.White else Palette.Dim))
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier.size(24.dp).clip(Shapes.pill).background(if (done) Palette.Teal else Color.Transparent)
                        .border(1.dp, if (done) Palette.Teal else if (open) Palette.White else Palette.Ghost, Shapes.pill),
                    contentAlignment = Alignment.Center,
                ) { if (done) Icon(Glyph.Check, Palette.BgBottom, 13.dp) else if (open) Text("${date.day}", style = label(10.sp, Palette.White)) }
            }
        }
    }
}

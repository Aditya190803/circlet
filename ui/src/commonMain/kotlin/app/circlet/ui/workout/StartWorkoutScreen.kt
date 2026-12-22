package app.circlet.ui.workout

import app.circlet.ui.design.IconButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.circlet.core.Sport
import app.circlet.ui.LocalMessenger
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.EmptyState
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.Palette
import app.circlet.ui.design.TextEntry
import app.circlet.ui.design.glyph
import app.circlet.ui.design.label
import app.circlet.ui.design.pressable
import app.circlet.ui.state.containerViewModel

@Composable
fun StartWorkoutScreen(onBack: () -> Unit, onStarted: () -> Unit) {
    val vm = containerViewModel { container, _ -> StartWorkoutViewModel(container.workouts, container.records, container.time) }
    val query by vm.query.collectAsStateWithLifecycle()
    val favourites by vm.favourites.collectAsStateWithLifecycle()
    val sports by vm.sports.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }
    LaunchedEffect(vm) { vm.started.collect { onStarted() } }

    Column(Modifier.fillMaxSize()) {
        DetailHeader("Start an activity", onBack = onBack)
        ScreenColumn {
            TextEntry(
                value = query,
                description = "Search activities",
                placeholder = "Search activities",
                onChange = vm::setQuery,
            )
            if (sports.all.isEmpty()) {
                EmptyState(
                    Glyph.Search,
                    "No matching activity",
                    "Try a shorter word, or choose Other if yours is not listed.",
                )
            }
            SportCard("Favourites", sports.favourites, favourites, vm)
            SportCard("Recent", sports.recent, favourites, vm)
            SportCard(if (query.isBlank()) "All activities" else "Matches", sports.all, favourites, vm)
        }
    }
}

@Composable
private fun SportCard(name: String, sports: List<Sport>, favourites: Set<Sport>, vm: StartWorkoutViewModel) {
    if (sports.isEmpty()) return
    Card(name) {
        sports.forEachIndexed { index, sport ->
            if (index > 0) Divider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 54.dp)
                        .pressable(pressedScale = 0.985f, role = Role.Button, onClickLabel = "Start ${sport.label()}") { vm.start(sport) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(sport.glyph(), tint = Palette.Dim, size = 22.dp)
                    Text(sport.label(), style = label(14.sp, Palette.White))
                }
                val liked = sport in favourites
                IconButton(
                    Glyph.Star,
                    if (liked) "Remove ${sport.label()} from favourites" else "Add ${sport.label()} to favourites",
                    if (liked) Palette.Warn else Palette.Faint,
                    filled = liked,
                ) { vm.setFavourite(sport, !liked) }
            }
        }
    }
}

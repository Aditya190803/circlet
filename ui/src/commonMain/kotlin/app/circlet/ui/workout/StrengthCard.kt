package app.circlet.ui.workout

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.circlet.core.EXERCISE_LIBRARY
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.circlet.core.MassUnit
import app.circlet.core.RecordShelf
import app.circlet.core.SettingsRepository
import app.circlet.core.StrengthLog
import app.circlet.core.StrengthSet
import app.circlet.core.UserRecords
import app.circlet.ui.LocalMessenger
import app.circlet.ui.design.Card
import app.circlet.ui.design.Chip
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.IconButton
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.TextEntry
import app.circlet.ui.design.Wheel
import app.circlet.ui.design.body
import app.circlet.ui.design.decimal
import app.circlet.ui.design.grouped
import app.circlet.ui.design.label
import app.circlet.ui.design.number
import app.circlet.ui.design.title
import app.circlet.ui.state.containerViewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The key sets are kept under while the workout is still being recorded and has no id. */
internal const val LIVE_SETS = "live"

private const val KG_IN_POUND = 0.45359237
private val COMMON_EXERCISES = listOf("Bench press", "Squat", "Deadlift", "Overhead press", "Row", "Pull-up", "Lunge", "Biceps curl")

/** The best estimated single lift for each exercise, over every logged workout but [except]. */
internal fun bestLifts(logs: Map<String, String>, except: String): Map<String, Double> = logs.filterKeys { it != except }.values
    .flatMap(StrengthLog::decode)
    .mapNotNull { set -> set.oneRepMaxKg?.let { set.exercise to it } }
    .groupBy({ it.first }, { it.second })
    .mapValues { (_, lifts) -> lifts.max() }

data class StrengthUi(val sets: List<StrengthSet>, val best: Map<String, Double>, val names: List<String>, val unit: MassUnit)

class StrengthViewModel(private val records: UserRecords, settings: SettingsRepository, private val key: String) : ViewModel() {
    val state: StateFlow<StrengthUi?> = combine(records.observe(RecordShelf.STRENGTH), settings.settings) { logs, prefs ->
        val used = logs.values.flatMap(StrengthLog::decode).groupingBy { it.exercise }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        StrengthUi(StrengthLog.decode(logs[key].orEmpty()), bestLifts(logs, key), (used + COMMON_EXERCISES).distinct().take(12), prefs.mass)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun save(sets: List<StrengthSet>) {
        viewModelScope.launch { records.put(RecordShelf.STRENGTH, key, sets.takeIf { it.isNotEmpty() }?.let(StrengthLog::encode)) }
    }
}

private fun Double.massIn(unit: MassUnit): String {
    val value = if (unit == MassUnit.POUND) this / KG_IN_POUND else this
    val rounded = (value * 2).roundToInt() / 2.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().grouped() else rounded.decimal()
}

private fun MassUnit.short() = if (this == MassUnit.POUND) "lb" else "kg"

/** The sets of one strength workout, with each exercise's best estimated single lift against the workouts before it. */
@Composable
fun StrengthCard(activityKey: String) {
    val vm = containerViewModel { c, _ -> StrengthViewModel(c.records, c.settings, activityKey) }
    val ui = vm.state.collectAsStateWithLifecycle().value ?: return
    val messenger = LocalMessenger.current
    var adding by remember { mutableStateOf(false) }
    val unit = ui.unit.short()
    Card("Sets") {
        if (ui.sets.isEmpty()) {
            Text("Log your sets to see volume and how each lift is moving.", style = body(13.sp))
        } else {
            for ((exercise, sets) in ui.sets.withIndex().groupBy { it.value.exercise }) {
                val lift = sets.mapNotNull { it.value.oneRepMaxKg }.maxOrNull()
                val best = ui.best[exercise]
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(exercise, style = title(15.sp))
                        if (lift != null) {
                            val gain = best?.let { lift - it }
                            Text(
                                "Est. 1-rep max ${lift.massIn(ui.unit)} $unit" + when {
                                    gain == null -> ""
                                    gain >= 0.5 -> " · new best, +${gain.massIn(ui.unit)}"
                                    else -> " · best ${best.massIn(ui.unit)}"
                                },
                                style = label(12.sp, if ((gain ?: 0.0) >= 0.5) Palette.Teal else Palette.Faint),
                            )
                        }
                    }
                }
                sets.forEachIndexed { number, (index, set) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${number + 1}", style = number(13.sp, Palette.Faint), modifier = Modifier.padding(end = 14.dp))
                        Text(
                            if (set.weightKg > 0) "${set.reps} × ${set.weightKg.massIn(ui.unit)} $unit" else "${set.reps} reps",
                            style = number(16.sp), modifier = Modifier.weight(1f),
                        )
                        IconButton(Glyph.Trash, "Remove set ${number + 1} of $exercise", Palette.Faint) {
                            val before = ui.sets
                            vm.save(before.filterIndexed { i, _ -> i != index })
                            messenger.offer("Set removed", "Undo") { vm.save(before) }
                        }
                    }
                }
                Divider()
            }
            Text(
                "Total volume ${StrengthLog.volumeKg(ui.sets).massIn(ui.unit)} $unit",
                style = body(13.sp, Palette.Dim), modifier = Modifier.padding(top = 10.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        SecondaryButton("Add set", glyph = Glyph.Plus) { adding = true }
    }
    if (adding) {
        SetSheet(ui, onDismiss = { adding = false }) { set ->
            vm.save(ui.sets + set)
            adding = false
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetSheet(ui: StrengthUi, onDismiss: () -> Unit, onAdd: (StrengthSet) -> Unit) {
    val last = ui.sets.lastOrNull()
    var exercise by remember { mutableStateOf(last?.exercise ?: "") }
    var muscles by remember { mutableStateOf<String?>(null) }
    var reps by remember { mutableIntStateOf(last?.reps ?: 8) }
    // Wheels step by 2.5 in the unit the user reads, so a set logged in kilograms stays on a round plate.
    val perStep = 2.5 * if (ui.unit == MassUnit.POUND) KG_IN_POUND else 1.0
    var steps by remember { mutableIntStateOf(((last?.weightKg ?: (20 * perStep / 2.5)) / perStep).roundToInt().coerceIn(0, 200)) }
    Sheet("Add a set", onDismiss) {
        TextEntry(exercise, "Exercise", placeholder = "Search or type an exercise", maxLength = 40) { exercise = it }
        Spacer(Modifier.height(8.dp))
        val typed = exercise.trim()
        val known = ui.names.any { it.equals(typed, ignoreCase = true) } || EXERCISE_LIBRARY.values.any { group -> group.any { it.equals(typed, ignoreCase = true) } }
        // Typing searches every group; a chosen exercise goes back to the group it came from.
        val shown = when {
            typed.isNotEmpty() && !known -> EXERCISE_LIBRARY.values.flatten().filter { it.contains(typed, ignoreCase = true) }.take(12)
            muscles != null -> EXERCISE_LIBRARY.getValue(muscles!!)
            else -> ui.names
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Yours", muscles == null) { muscles = null }
            for (group in EXERCISE_LIBRARY.keys) Chip(group, muscles == group) { muscles = group }
        }
        Divider()
        FlowRow(Modifier.heightIn(max = 168.dp).verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (name in shown) Chip(name, name.equals(exercise.trim(), ignoreCase = true)) { exercise = name }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Reps", style = label(12.sp))
                Wheel((1..50).map { "$it" }, reps - 1, "Reps", loop = false) { reps = it + 1 }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Weight, ${ui.unit.short()}", style = label(12.sp))
                Wheel((0..200).map { (it * 2.5).let { w -> if (w % 1.0 == 0.0) "${w.toInt()}" else w.decimal() } }, steps, "Weight", width = 104.dp, loop = false) { steps = it }
            }
        }
        PrimaryButton("Add set", enabled = exercise.isNotBlank()) { onAdd(StrengthSet(exercise.trim(), reps, steps * perStep)) }
        Box(Modifier.height(4.dp))
    }
}

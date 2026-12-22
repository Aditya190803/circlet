package app.circlet.ui.coach

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.circlet.core.JournalRepository
import app.circlet.core.MetricsRepository
import app.circlet.core.Outcome
import app.circlet.core.TagCorrelation
import app.circlet.core.TimeSource
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.TextEntry
import app.circlet.ui.design.TimeFormat
import app.circlet.ui.design.body
import app.circlet.ui.design.title
import app.circlet.ui.state.containerViewModel
import app.circlet.ui.state.today
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus

private const val DAYS_READ = 59

class CoachViewModel(metrics: MetricsRepository, journal: JournalRepository, time: TimeSource, format: TimeFormat) : ViewModel() {
    private val today = time.today()
    private val correlations = flow {
        emit(emptyList<TagCorrelation>())
        emit((journal.correlations() as? Outcome.Ok)?.value.orEmpty())
    }

    val facts: StateFlow<CoachFacts?> = combine(
        metrics.observeRange(today.minus(DAYS_READ, DateTimeUnit.DAY), today), journal.tags, correlations,
    ) { days, tags, found ->
        val now = days.last()
        CoachFacts(now, days, tags, found, now.sleepNeed.recommendedBedtime?.let(format::time))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Questions about the user's own data, answered on the phone from stored numbers. */
@Composable
fun CoachScreen(onBack: () -> Unit) {
    val format = LocalTimeFormat.current
    val vm = containerViewModel { c, _ -> CoachViewModel(c.metrics, c.journal, c.time, format) }
    val facts by vm.facts.collectAsStateWithLifecycle()
    var asked by rememberSaveable { mutableStateOf<Question?>(null) }
    var typed by rememberSaveable { mutableStateOf("") }
    var lost by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Ask about your data", onBack = onBack)
        ScreenColumn {
            TextEntry(typed, "Your question", placeholder = "Ask about sleep, strain, stress…", maxLength = 120) { typed = it; lost = false }
            SecondaryButton("Ask", enabled = typed.isNotBlank(), glyph = Glyph.Bulb) {
                val found = questionFor(typed)
                if (found == null) lost = true else asked = found
            }
            if (lost) Text("I can only answer from what Circlet records. Try one of the questions below.", style = body(13.sp, Palette.Warn))
            val question = asked
            if (question != null) {
                Card {
                    Text(question.text, style = title(17.sp))
                    Spacer(Modifier.height(10.dp))
                    val known = facts
                    if (known == null) Skeleton(Modifier.fillMaxWidth().height(60.dp))
                    else for (line in answer(question, known)) Text(line, style = body(15.sp, Palette.White), modifier = Modifier.padding(bottom = 8.dp))
                }
            }
            Card("Questions") {
                (Question.entries - setOfNotNull(question)).forEachIndexed { index, next ->
                    if (index > 0) Divider()
                    ListRow(next.text, onClick = { asked = next; lost = false })
                }
            }
            Text(
                "Answers are worked out on this phone from your own numbers. They are not medical advice.",
                style = body(12.sp, Palette.Faint),
            )
        }
    }
}

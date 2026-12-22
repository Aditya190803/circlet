package app.circlet.ui.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.circlet.core.JournalEntry
import app.circlet.core.JournalRepository
import app.circlet.core.JournalTag
import app.circlet.core.MetricsRepository
import app.circlet.core.Outcome
import app.circlet.core.RecordShelf
import app.circlet.core.SettingsRepository
import app.circlet.core.TimeSource
import app.circlet.core.UserRecords
import app.circlet.ui.LocalMessenger
import app.circlet.ui.design.Chip
import app.circlet.ui.design.DatePattern
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.QuietButton
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.body
import app.circlet.ui.design.words
import app.circlet.ui.state.containerViewModel
import app.circlet.ui.state.hasData
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

private const val ASKED = "asked"

/** Before this someone is still in the evening they would be asked about. */
private const val MORNING_HOUR = 4

/** The day to ask about at [now], or null when today's question was already asked or it is too early. */
internal fun morningQuestion(now: LocalDateTime, lastAsked: String?): LocalDate? =
    if (now.hour < MORNING_HOUR || lastAsked == now.date.toString()) null else now.date.minus(1, DateTimeUnit.DAY)

/** Asks for yesterday's journal once a day, when that day was recorded and nothing is logged for it. */
class MorningJournalViewModel(
    private val journal: JournalRepository,
    private val metrics: MetricsRepository,
    private val records: UserRecords,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : ViewModel() {
    val tags: StateFlow<List<JournalTag>> = journal.tags

    /** The day being asked about, or null when there is nothing to ask. */
    val asking = MutableStateFlow<LocalDate?>(null)

    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = messageChannel.receiveAsFlow()
    private var job: Job? = null

    fun check() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            val lastAsked = records.observe(RecordShelf.MORNING_JOURNAL).first()[ASKED]
            val date = morningQuestion(time.now().toLocalDateTime(time.zone()), lastAsked)
            asking.value = date?.takeIf {
                journal.observeEntry(it).first() == null && metrics.observeDay(it).first().hasData && settings.settings.value.askYesterday
            }
        }
    }

    /** An entry with no tags is kept too: it says none of them happened, which the comparisons need. */
    fun save(date: LocalDate, tagIds: Set<String>) {
        viewModelScope.launch {
            when (val result = journal.saveEntry(JournalEntry(date, tagIds, ""))) {
                is Outcome.Ok -> {
                    settle()
                    messageChannel.send("Yesterday is logged.")
                }
                is Outcome.Err -> messageChannel.send(result.error.words())
            }
        }
    }

    /** Not today: the question waits until tomorrow. */
    fun later() {
        viewModelScope.launch { settle() }
    }

    private suspend fun settle() {
        asking.value = null
        records.put(RecordShelf.MORNING_JOURNAL, ASKED, time.now().toLocalDateTime(time.zone()).date.toString())
    }
}

/** The question itself. [visible] is false away from Home, so it never covers something the user opened. */
@Composable
fun MorningJournal(visible: Boolean, onOpenJournal: (LocalDate) -> Unit) {
    if (!visible) return
    val vm = containerViewModel { c, _ -> MorningJournalViewModel(c.journal, c.metrics, c.records, c.settings, c.time) }
    val messenger = LocalMessenger.current
    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }
    LifecycleResumeEffect(vm) {
        vm.check()
        onPauseOrDispose {}
    }
    val asking by vm.asking.collectAsStateWithLifecycle()
    val tags by vm.tags.collectAsStateWithLifecycle()
    val date = asking ?: return
    YesterdaySheet(
        date, tags,
        onSave = { vm.save(date, it) },
        onDetails = {
            vm.later()
            onOpenJournal(date)
        },
        onLater = vm::later,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YesterdaySheet(date: LocalDate, tags: List<JournalTag>, onSave: (Set<String>) -> Unit, onDetails: () -> Unit, onLater: () -> Unit) {
    var picked by rememberSaveable(date) { mutableStateOf(emptyList<String>()) }
    Sheet("How was yesterday?", onDismiss = onLater) {
        Text("Tap what happened on ${DatePattern("EEEE, MMMM d").format(date)}. It shows what moves your recovery.", style = body(14.sp))
        Spacer(Modifier.height(16.dp))
        FlowRow(
            Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tags.forEach { tag ->
                Chip(tag.name, tag.id in picked) { picked = if (tag.id in picked) picked - tag.id else picked + tag.id }
            }
        }
        Spacer(Modifier.height(20.dp))
        PrimaryButton(if (picked.isEmpty()) "None of these" else "Save") { onSave(picked.toSet()) }
        QuietButton("Add amounts or a note", onClick = onDetails)
        QuietButton("Not today", onClick = onLater)
    }
}

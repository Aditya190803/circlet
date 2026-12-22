package app.circlet.ui.journal

import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.minus
import kotlinx.datetime.DateTimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import app.circlet.core.UserRecords
import app.circlet.core.RecordShelf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.circlet.core.CorrelationMetric
import app.circlet.core.JournalEntry
import app.circlet.core.JournalRepository
import app.circlet.core.JournalTag
import app.circlet.core.Outcome
import app.circlet.core.TagCorrelation
import app.circlet.ui.design.words
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** The saved state of one day. [savedNote] is what the repository holds, not what is typed. */
data class JournalDay(val date: LocalDate, val tagIds: Set<String>, val savedNote: String)

private const val NOTE_PAUSE_MS = 700L

/** Tags and the note for one day, with tag management. */
class JournalViewModel(private val journal: JournalRepository, private val records: UserRecords) : ViewModel() {
    val tags: StateFlow<List<JournalTag>> = journal.tags

    private val dayState = MutableStateFlow<JournalDay?>(null)

    /** Null while the day is loading. */
    val day: StateFlow<JournalDay?> = dayState.asStateFlow()

    /** The note as typed. It follows the saved note until the user edits it. */
    val noteDraft = MutableStateFlow("")

    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = messageChannel.receiveAsFlow()

    private var shownDate: LocalDate? = null
    private var dateJob: Job? = null
    private var noteEdited = false
    private var noteJob: Job? = null

    /** What was logged the day before the one shown, offered for copying. Empty when there was nothing. */
    val dayBefore = MutableStateFlow<Set<String>>(emptySet())

    /** How many of each tag on the day shown, where the user said. */
    val amounts = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** Follows the entry for [date]. Does nothing when that day is already shown. */
    fun open(date: LocalDate) {
        if (date == shownDate) return
        saveNote()
        shownDate = date
        dayBefore.value = emptySet()
        amounts.value = emptyMap()
        noteEdited = false
        dayState.value = null
        noteDraft.value = ""
        dateJob?.cancel()
        dateJob = viewModelScope.launch {
            launch { dayBefore.value = journal.observeEntry(date.minus(1, DateTimeUnit.DAY)).first()?.tagIds.orEmpty() }
            launch {
                records.observe(RecordShelf.JOURNAL_AMOUNT).collect { all ->
                    amounts.value = all.filterKeys { it.startsWith("$date/") }
                        .mapNotNull { (key, value) -> value.toIntOrNull()?.let { key.substringAfter('/') to it } }.toMap()
                }
            }
            journal.observeEntry(date).collect { entry: JournalEntry? ->
                val saved = JournalDay(date, entry?.tagIds.orEmpty(), entry?.note.orEmpty())
                dayState.value = saved
                if (!noteEdited) noteDraft.value = saved.savedNote
            }
        }
    }

    fun toggle(tagId: String) {
        val current = dayState.value ?: return
        save(JournalEntry(current.date, toggleTag(current.tagIds, tagId), current.savedNote))
        if (tagId in current.tagIds) setAmount(tagId, 0)
    }

    /** How many of a tag, such as cups of coffee. One is the same as just logging it, so nothing is stored for it. */
    fun setAmount(tagId: String, amount: Int) {
        val date = shownDate ?: return
        viewModelScope.launch {
            val result = records.put(RecordShelf.JOURNAL_AMOUNT, "$date/$tagId", amount.takeIf { it > 1 }?.toString())
            if (result is Outcome.Err) messageChannel.send(result.error.words())
        }
    }

    fun copyDayBefore() {
        val current = dayState.value ?: return
        val known = tags.value.map { it.id }.toSet()
        save(JournalEntry(current.date, current.tagIds + dayBefore.value.intersect(known), current.savedNote))
    }

    fun onNoteChange(text: String) {
        noteEdited = true
        noteDraft.value = text
        noteJob?.cancel()
        noteJob = viewModelScope.launch {
            delay(NOTE_PAUSE_MS)
            saveNote()
        }
    }

    /** Saves the note if it was changed. It runs after a pause in typing and when the day or the screen is left. */
    fun saveNote() {
        val current = dayState.value ?: return
        val note = noteDraft.value.trim()
        noteJob?.cancel()
        if (!noteEdited || note == current.savedNote) return
        save(JournalEntry(current.date, current.tagIds, note)) { if (noteDraft.value.trim() == note) noteEdited = false }
    }

    /** Dates with an entry, for the week strip. */
    val logged: StateFlow<Set<LocalDate>> = journal.observeLoggedDates().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun addTag(name: String) = addTag(JournalTag(newCustomTagId(), name.trim(), builtIn = false))

    fun addTag(tag: JournalTag) {
        viewModelScope.launch {
            when (val result = journal.saveTag(tag)) {
                is Outcome.Ok -> Unit
                is Outcome.Err -> messageChannel.send(result.error.words())
            }
        }
    }

    fun removeTag(tag: JournalTag) {
        if (!tag.canRemove()) return
        viewModelScope.launch {
            when (val result = journal.deleteTag(tag.id)) {
                is Outcome.Ok -> Unit
                is Outcome.Err -> messageChannel.send(result.error.words())
            }
        }
    }

    private fun save(entry: JournalEntry, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            when (val result = journal.saveEntry(entry)) {
                is Outcome.Ok -> onSaved()
                is Outcome.Err -> messageChannel.send(result.error.words())
            }
        }
    }
}

sealed interface InsightsState {
    data object Loading : InsightsState
    data class Failed(val message: String) : InsightsState
    data class Ready(val tags: List<JournalTag>, val correlations: List<TagCorrelation>) : InsightsState
}

/** Correlations for every tag against the chosen metric. */
class JournalInsightsViewModel(private val journal: JournalRepository) : ViewModel() {
    val metric = MutableStateFlow(CorrelationMetric.RECOVERY)

    private val state = MutableStateFlow<InsightsState>(InsightsState.Loading)
    val uiState: StateFlow<InsightsState> = state.asStateFlow()

    init {
        load()
    }

    fun load() {
        state.value = InsightsState.Loading
        viewModelScope.launch {
            state.value = when (val result = journal.correlations()) {
                is Outcome.Ok -> InsightsState.Ready(journal.tags.value, result.value)
                is Outcome.Err -> InsightsState.Failed(result.error.words())
            }
        }
    }

    fun select(metric: CorrelationMetric) {
        this.metric.value = metric
    }
}

package app.circlet.ui.journal

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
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
import app.circlet.ui.design.BackHandler
import app.circlet.ui.design.DatePattern
import app.circlet.ui.design.Divider
import app.circlet.ui.design.EaseOutExpo
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.IconButton
import app.circlet.ui.design.Motion
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.Space
import app.circlet.ui.design.TextEntry
import app.circlet.ui.design.body
import app.circlet.ui.design.caps
import app.circlet.ui.design.label
import app.circlet.ui.design.pressable
import app.circlet.ui.design.title
import app.circlet.ui.design.words
import app.circlet.ui.state.containerViewModel
import app.circlet.ui.state.hasData
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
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

    /** What was logged the day before that, offered for copying. Null when there was nothing. */
    val dayBefore = MutableStateFlow<DayBefore?>(null)

    /** The journal of the days before it, for the dots beside each line. */
    val week = MutableStateFlow<List<LoggedDay>>(emptyList())

    /** What the day came to. It keeps up with this morning's scores, which can arrive while the page is open. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val recap: StateFlow<DayRecap?> = asking.filterNotNull().flatMapLatest { date ->
        combine(metrics.observeDay(date), metrics.observeDay(date.plus(1, DateTimeUnit.DAY))) { day, next -> DayRecap(day, next) as DayRecap? }
            .catch { emit(null) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = messageChannel.receiveAsFlow()
    private var job: Job? = null
    private var saving: Job? = null

    fun check() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            val lastAsked = records.observe(RecordShelf.MORNING_JOURNAL).first()[ASKED]
            val date = morningQuestion(time.now().toLocalDateTime(time.zone()), lastAsked)
            // Coming back to an open question keeps it and its answers, even when part of a save has already landed.
            if (date != null && date == asking.value) return@launch
            val asked = date?.takeIf {
                journal.observeEntry(it).first() == null && metrics.observeDay(it).first().hasData && settings.settings.value.askYesterday
            }
            if (asked != null) {
                week.value = daysBefore(asked).map { LoggedDay(it, journal.observeEntry(it).first()?.tagIds) }
                val last = week.value.last()
                dayBefore.value = if (last.tagIds.isNullOrEmpty()) null else DayBefore(last.tagIds, amountsOn(last.date, records.observe(RecordShelf.JOURNAL_AMOUNT).first()))
            }
            asking.value = asked
        }
    }

    /** An entry with no tags is kept too: it says none of them happened, which the comparisons need. */
    fun save(date: LocalDate, answers: CheckIn) {
        if (saving?.isActive == true) return
        saving = viewModelScope.launch {
            val happened = answers.happened(tags.value)
            when (val result = journal.saveEntry(JournalEntry(date, happened, answers.note.trim()))) {
                is Outcome.Ok -> {
                    val stored = amountsOn(date, records.observe(RecordShelf.JOURNAL_AMOUNT).first())
                    val failed = answers.amountChanges(happened, stored)
                        .map { (tagId, amount) -> records.put(RecordShelf.JOURNAL_AMOUNT, "$date/$tagId", amount?.toString()) }
                        .firstNotNullOfOrNull { it as? Outcome.Err }
                    // The page stays open with its answers, so saving again writes the counts that are missing.
                    if (failed == null) settle()
                    messageChannel.send(failed?.error?.words() ?: "Yesterday is logged.")
                }
                is Outcome.Err -> messageChannel.send(result.error.words())
            }
        }
    }

    fun addTag(name: String) = report { journal.saveTag(JournalTag(newCustomTagId(), name.trim(), builtIn = false)) }

    fun removeTag(tag: JournalTag) {
        if (tag.canRemove()) report { journal.deleteTag(tag.id) }
    }

    private fun report(change: suspend () -> Outcome<*>) {
        viewModelScope.launch {
            val result = change()
            if (result is Outcome.Err) messageChannel.send(result.error.words())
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

/** The question itself, over the whole screen. [visible] is false away from Home, so it never covers something the user opened. */
@Composable
fun MorningJournal(visible: Boolean) {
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
    val dayBefore by vm.dayBefore.collectAsStateWithLifecycle()
    val week by vm.week.collectAsStateWithLifecycle()
    val recap by vm.recap.collectAsStateWithLifecycle()
    // Kept after the answer so the page still has its day while it leaves.
    var shown by remember { mutableStateOf<LocalDate?>(null) }
    if (asking != null) shown = asking
    BackHandler(asking != null, vm::later)
    AnimatedVisibility(
        visible = asking != null,
        enter = fadeIn(tween(Motion.ENTER)) + slideInVertically(tween(Motion.RISE, easing = EaseOutExpo)) { it / 12 },
        exit = fadeOut(tween(Motion.EXIT)),
    ) {
        shown?.let { date ->
            CheckInPage(
                date, tags, dayBefore, week, recap,
                onSave = { vm.save(date, it) },
                onLater = vm::later,
                onAddTag = vm::addTag,
                onRemoveTag = vm::removeTag,
            )
        }
    }
}

@Composable
private fun CheckInPage(
    date: LocalDate,
    tags: List<JournalTag>,
    dayBefore: DayBefore?,
    week: List<LoggedDay>,
    recap: DayRecap?,
    onSave: (CheckIn) -> Unit,
    onLater: () -> Unit,
    onAddTag: (String) -> Unit,
    onRemoveTag: (JournalTag) -> Unit,
) {
    var state by rememberSaveable(date, stateSaver = CheckIn.Saver) { mutableStateOf(CheckIn()) }
    var managing by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Background)
            // Touches that miss a control must not reach Home underneath.
            .pointerInput(Unit) {}
            .statusBarsPadding()
            .imePadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(Glyph.Close, "Not today", onClick = onLater)
            Text("JOURNAL", style = caps(12.sp), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            IconButton(Glyph.Edit, "Manage tags") { managing = true }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            Text("How was yesterday?", style = title(28.sp))
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(DatePattern("EEEE, MMMM d").format(date), style = body(15.sp), modifier = Modifier.weight(1f))
                if (dayBefore != null) {
                    LinkText("Same as ${DatePattern("EEEE").format(date.minus(1, DateTimeUnit.DAY))}") { state = state.sameAs(dayBefore, tags) }
                }
            }
            RecapPanel(date, recap)
            AnswerHeader(week)
            for ((group, members) in groupTags(tags)) {
                if (group != null) Text(group, style = title(15.sp), modifier = Modifier.padding(top = 24.dp, bottom = 10.dp))
                for (tag in members) {
                    Divider()
                    AnswerRow(tag, week, state.answers[tag.id]) { state = state.answer(tag.id, it) }
                    if (state.answers[tag.id] == true && (tag.isCounted() || state.amountOf(tag.id) > 1)) {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("How many?", style = body(15.sp), modifier = Modifier.weight(1f))
                            Stepper(tag.name, state.amountOf(tag.id)) { state = state.withAmount(tag.id, it) }
                        }
                    }
                }
            }
            Divider()
            Spacer(Modifier.height(16.dp))
            TextEntry(state.note, "Note for this day", placeholder = "Anything else about the day?", maxLength = MAX_NOTE, lines = 3) { state = state.copy(note = it) }
            Spacer(Modifier.height(16.dp))
        }
        Divider()
        Column(Modifier.background(Palette.BgBottom).navigationBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text(
                if (tags.all { it.id in state.answers }) "All answered." else "Lines you leave blank are saved as no.",
                style = body(13.sp), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            )
            PrimaryButton("Save") { onSave(state) }
        }
    }
    if (managing) TagManager(tags, onAdd = onAddTag, onRemove = onRemoveTag, onDismiss = { managing = false })
}

/** One behaviour, how the days before went, and a no and a yes. A null [answer] is a line still blank. */
@Composable
private fun AnswerRow(tag: JournalTag, week: List<LoggedDay>, answer: Boolean?, onAnswer: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tag.name, style = label(16.sp, Palette.White), modifier = Modifier.weight(1f).padding(end = 8.dp))
        WeekDots(tag.id, week)
        Spacer(Modifier.width(10.dp))
        AnswerBox(Glyph.Close, "${tag.name}: no", answer == false, Palette.White) { onAnswer(false) }
        AnswerBox(Glyph.Check, "${tag.name}: yes", answer == true, Palette.Teal) { onAnswer(true) }
    }
}

@Composable
private fun AnswerBox(glyph: Glyph, description: String, chosen: Boolean, fill: Color, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val ground by animateColorAsState(if (chosen) fill else Palette.Veil, tween(180), label = "answerGround")
    Box(
        Modifier
            .size(Space.touch)
            .toggleable(value = chosen, role = Role.Checkbox) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(38.dp).clip(Shapes.tile).background(ground), contentAlignment = Alignment.Center) {
            Icon(glyph, if (chosen) Palette.BgBottom else Palette.Dim, 19.dp)
        }
    }
}

@Composable
private fun LinkText(text: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = Space.touch).clip(Shapes.tile).pressable(onClick = onClick).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = label(14.sp, Palette.White).copy(textDecoration = TextDecoration.Underline)) }
}

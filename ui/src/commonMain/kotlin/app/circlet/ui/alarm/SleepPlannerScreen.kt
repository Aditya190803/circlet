package app.circlet.ui.alarm

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.circlet.core.AlarmController
import app.circlet.core.MetricKind
import app.circlet.core.MetricsRepository
import app.circlet.core.Outcome
import app.circlet.core.PLANNER_ALARM_ID
import app.circlet.core.Reminder
import app.circlet.core.SettingsRepository
import app.circlet.core.SleepGoal
import app.circlet.core.SleepNeed
import app.circlet.core.SleepPlan
import app.circlet.core.StrapAlarm
import app.circlet.core.TimeSource
import app.circlet.core.UserSettings
import app.circlet.core.nextClock
import app.circlet.core.planSleep
import app.circlet.ui.LocalMessenger
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.EmptyState
import app.circlet.ui.design.Figure
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.Segmented
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.TimeWheel
import app.circlet.ui.design.Toggle
import app.circlet.ui.design.body
import app.circlet.ui.design.decimal
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.minutesWords
import app.circlet.ui.design.words
import app.circlet.ui.state.containerViewModel
import app.circlet.ui.state.today
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

private const val EFFICIENCY_NIGHTS = 14
private const val DEFAULT_WAKE = 7 * 60

/** What tonight asks for, and how the last two weeks were slept. */
data class NightFacts(val need: SleepNeed, val efficiencies: List<Double>) {
    /** The clock time a full night ends when it starts at the recommended bedtime. */
    fun wakeFrom(zone: TimeZone): LocalTime? {
        val bed = need.recommendedBedtime ?: return null
        val asleep = need.duration.value ?: return null
        val inBed = bed - planSleep(bed, asleep, SleepGoal.PEAK, efficiencies).bedtime
        val wake = (bed + inBed).toLocalDateTime(zone)
        // Five-minute marks read as an alarm; 6:43 reads as a sum.
        return LocalTime(wake.hour, wake.minute / 5 * 5)
    }
}

internal fun MetricsRepository.night(today: LocalDate): Flow<NightFacts> = combine(
    observeDay(today),
    observeTrend(MetricKind.SLEEP_EFFICIENCY, today.minus(EFFICIENCY_NIGHTS, DateTimeUnit.DAY), today),
) { day, nights -> NightFacts(day.sleepNeed, nights.mapNotNull { it.value.value }) }

data class PlannerUi(
    val now: Instant,
    val wakeMinute: Int,
    val goal: SleepGoal,
    val need: Duration?,
    val plan: SleepPlan?,
    val alarm: StrapAlarm?,
    val remind: Boolean,
)

class SleepPlannerViewModel(
    metrics: MetricsRepository,
    private val alarms: AlarmController,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : ViewModel() {
    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = messageChannel.receiveAsFlow()
    private val minutes = flow { while (true) { emit(time.now()); delay(30_000) } }

    val state: StateFlow<PlannerUi?> = combine(metrics.night(time.today()), alarms.alarms, settings.settings, minutes) { night, list, prefs, now ->
        val zone = time.zone()
        val wake = prefs.plannerWakeMinute
            ?: earliestNext(list, now, zone)?.alarm?.time?.let { it.hour * 60 + it.minute }
            ?: night.wakeFrom(zone)?.let { it.hour * 60 + it.minute } ?: DEFAULT_WAKE
        val need = night.need.duration.value
        PlannerUi(
            now, wake, prefs.plannerGoal, need,
            need?.let { planSleep(nextClock(wake, now, zone), it, prefs.plannerGoal, night.efficiencies) },
            list.find { it.id == PLANNER_ALARM_ID && it.enabled },
            Reminder.BEDTIME in prefs.reminders,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setWake(minute: Int) = change { it.copy(plannerWakeMinute = minute) }

    fun setGoal(goal: SleepGoal) = change { it.copy(plannerGoal = goal) }

    fun setReminder(on: Boolean) = change {
        it.copy(reminders = if (on) it.reminders + Reminder.BEDTIME else it.reminders - Reminder.BEDTIME)
    }

    /** Sets the planner's own alarm, once, at the planned time. Planning again moves it. */
    fun setAlarm(minute: Int, done: String) {
        viewModelScope.launch {
            val alarm = StrapAlarm(PLANNER_ALARM_ID, LocalTime(minute / 60, minute % 60), emptySet(), Duration.ZERO, enabled = true)
            // The plan is saved first, so the bedtime reminder follows it even while the strap is away.
            settings.update(settings.settings.value.copy(plannerWakeMinute = minute))
            val result = alarms.set(alarm)
            messageChannel.send(if (result is Outcome.Err) result.error.words() else done)
        }
    }

    private fun change(edit: (UserSettings) -> UserSettings) {
        viewModelScope.launch { settings.update(edit(settings.settings.value)) }
    }
}

private val GOAL_NAMES = listOf("Peak", "Perform", "Get by")

/** Picks a wake time and how full a night to aim for, and works back to a bedtime. */
@Composable
fun SleepPlannerScreen(onBack: () -> Unit) {
    val vm = containerViewModel { c, _ -> SleepPlannerViewModel(c.metrics, c.alarms, c.settings, c.time) }
    val state by vm.state.collectAsStateWithLifecycle()
    val messenger = LocalMessenger.current
    val format = LocalTimeFormat.current
    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Sleep planner", onBack = onBack)
        ScreenColumn {
            val ui = state
            if (ui == null) {
                Skeleton(Modifier.fillMaxWidth().height(260.dp))
                return@ScreenColumn
            }
            val plan = ui.plan
            if (plan == null) {
                Card { EmptyState(Glyph.Moon, "No sleep need yet", "Wear the strap for a night and Circlet can work out your bedtime.") }
            } else {
                Card("Tonight") {
                    Row(Modifier.fillMaxWidth()) {
                        Figure(format.time(plan.bedtime), "Be in bed by", Palette.Sleep, modifier = Modifier.weight(1f))
                        Figure(plan.asleep.hoursMinutes(), "Asleep for", alignEnd = true, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    val left = (plan.bedtime - ui.now).inWholeMinutes
                    Text(
                        if (left > 0) "That is ${minutesWords(left)} from now."
                        else "That time has passed. In bed now, you would have ${minutesWords((plan.wake - ui.now).inWholeMinutes)} before the alarm.",
                        style = body(14.sp, if (left > 0) Palette.White else Palette.Warn),
                    )
                    val slept = plan.efficiencyPercent
                    // Near a hundred there is no room worth explaining.
                    if (slept == null || slept < 98) Text(
                        if (slept != null) "Leaves room for the time you usually lie awake: you sleep ${slept.decimal(0)}% of your time in bed."
                        else "Does not yet leave room for time awake. That needs a few recorded nights.",
                        style = body(12.sp, Palette.Faint), modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            Card("Wake up at") {
                key(vm) { TimeWheel(LocalTime(ui.wakeMinute / 60, ui.wakeMinute % 60)) { vm.setWake(it.hour * 60 + it.minute) } }
            }
            Card("How full a night") {
                Segmented(GOAL_NAMES, ui.goal.ordinal) { vm.setGoal(SleepGoal.entries[it]) }
                Spacer(Modifier.height(10.dp))
                Text(
                    when (ui.goal) {
                        SleepGoal.PEAK -> "All of the sleep you need."
                        SleepGoal.PERFORM -> "85% of the sleep you need. Fine for most days."
                        SleepGoal.GET_BY -> "70% of the sleep you need. The rest is added to your sleep debt."
                    },
                    style = body(13.sp),
                )
            }
            if (plan == null) return@ScreenColumn
            val wake = format.time(plan.wake)
            val set = ui.alarm?.time?.let { it.hour * 60 + it.minute } == ui.wakeMinute
            PrimaryButton(if (set) "Alarm set for $wake" else "Set alarm for $wake", enabled = !set) { vm.setAlarm(ui.wakeMinute, "Alarm set for $wake") }
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Remind me half an hour before bedtime", style = body(14.sp, Palette.White), modifier = Modifier.weight(1f))
                    Toggle(ui.remind, "Bedtime reminder", onChange = vm::setReminder)
                }
            }
        }
    }
}

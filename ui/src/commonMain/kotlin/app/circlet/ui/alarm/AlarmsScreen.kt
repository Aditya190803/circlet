package app.circlet.ui.alarm

import kotlinx.datetime.DayOfWeek
import app.circlet.ui.design.displayName
import app.circlet.ui.design.defaultLocale
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.DayNameStyle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import app.circlet.ui.design.minutesWords
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.TimeWheel
import app.circlet.ui.design.SecondaryButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.circlet.core.LinkState
import app.circlet.core.StrapAlarm
import app.circlet.ui.LocalMessenger
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.EmptyState
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.NoticeCard
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.QuietButton
import app.circlet.ui.design.Segmented
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.SmallButton
import app.circlet.ui.design.Space
import app.circlet.ui.design.Tag
import app.circlet.ui.design.Toggle
import app.circlet.ui.design.body
import app.circlet.ui.design.label
import app.circlet.ui.design.number
import app.circlet.ui.design.pressable
import app.circlet.ui.state.containerViewModel
import kotlinx.datetime.LocalTime

/** The alarm being edited in the sheet. [isNew] is true for an alarm not yet saved. */
private data class Editing(val alarm: StrapAlarm, val isNew: Boolean)

@Composable
fun AlarmsScreen(onBack: () -> Unit, onOpenPlanner: () -> Unit) {
    val vm = containerViewModel { container, _ ->
        AlarmViewModel(container.alarms, container.strap, container.metrics, container.time)
    }
    val messenger = LocalMessenger.current
    val state by vm.state.collectAsStateWithLifecycle()
    val twentyFourHour = LocalTimeFormat.current.twentyFourHour
    var editing by remember { mutableStateOf<Editing?>(null) }

    LaunchedEffect(vm) { vm.messages.collect { messenger.show(it) } }

    Column(Modifier.fillMaxSize()) {
        DetailHeader("Alarms", onBack = onBack)
        ScreenColumn {
            when (val s = state) {
                AlarmUiState.Loading -> {
                    Card(title = "Next alarm") { Skeleton(Modifier.fillMaxWidth().height(14.dp)) }
                    Card(title = "Alarms") { Skeleton(Modifier.fillMaxWidth().height(14.dp)) }
                }
                is AlarmUiState.Ready -> {
                    val next = s.next
                    if (next != null || s.alarms.isNotEmpty()) Card(title = "Next alarm") {
                        if (next != null) {
                            Text(formatAlarmTime(next.alarm.time, twentyFourHour), style = number(34.sp, Palette.Teal))
                            Text("Rings in ${minutesWords((next.at - s.now).inWholeMinutes + 1)}", style = body(14.sp, Palette.White))
                            Text(describeDays(next.alarm.weekdays), style = body(13.sp, Palette.Dim))
                            s.bedtimeFor(next.at)?.let {
                                Text(
                                    "Be in bed by ${LocalTimeFormat.current.time(it)} to get the ${s.need?.hoursMinutes()} you need.",
                                    style = body(13.sp, Palette.Faint), modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        } else {
                            EmptyState(
                                glyph = Glyph.Alarm,
                                heading = "No alarm set",
                                text = "Alarms are stored on the strap, which buzzes at the set time. The next one you turn on shows here.",
                            )
                        }
                    }

                    if (s.link != LinkState.CONNECTED) {
                        NoticeCard(
                            glyph = Glyph.Strap,
                            heading = "Strap not connected",
                            text = "Alarms are kept on the strap. Connect it to send a test buzz.",
                        )
                    }

                    Card(
                        title = "Alarms",
                        trailing = { SmallButton(text = "Add", onClick = { editing = Editing(newAlarm(), true) }) },
                    ) {
                        if (s.alarms.isEmpty()) {
                            EmptyState(
                                glyph = Glyph.Alarm,
                                heading = "No alarms",
                                text = "Add one and it is stored on the strap, so it still rings if the phone is off.",
                            )
                        } else {
                            s.alarms.forEachIndexed { index, alarm ->
                                if (index > 0) Divider()
                                AlarmRow(
                                    alarm = alarm,
                                    twentyFourHour = twentyFourHour,
                                    onEdit = { editing = Editing(alarm, false) },
                                    onToggle = { vm.toggle(alarm, it) },
                                )
                            }
                        }
                    }

                    SecondaryButton("Plan tonight's sleep", glyph = Glyph.Moon, onClick = onOpenPlanner)
                    QuietButton(
                        text = "Test buzz",
                        color = Palette.Teal,
                        enabled = s.link == LinkState.CONNECTED,
                        onClick = { vm.buzz() },
                    )
                }
            }
        }
    }

    editing?.let { e ->
        Sheet(title = if (e.isNew) "New alarm" else "Edit alarm", onDismiss = { editing = null }) {
            AlarmEditor(
                existing = e.alarm,
                suggested = (state as? AlarmUiState.Ready)?.suggestedWake,
                // Saving also arms the strap, which can take a while to answer, so the sheet does not wait for it.
                onSave = { alarm ->
                    vm.save(alarm)
                    editing = null
                },
            )
            if (!e.isNew) {
                QuietButton(text = "Delete alarm", color = Palette.Danger) {
                    vm.remove(e.alarm) { messenger.offer("Alarm deleted", "Undo") { vm.restore(e.alarm) } }
                    editing = null
                }
            }
        }
    }
}

@Composable
private fun AlarmRow(
    alarm: StrapAlarm,
    twentyFourHour: Boolean,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val time = formatAlarmTime(alarm.time, twentyFourHour)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Space.touch),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .pressable(pressedScale = 0.985f, role = Role.Button, onClickLabel = "Edit alarm $time", onClick = onEdit),
        ) {
            Text(
                time,
                style = number(26.sp, if (alarm.enabled) Palette.White else Palette.Faint),
            )
            Text(describeDays(alarm.weekdays), style = label(11.sp, Palette.Faint))
            val caption = smartWakeCaption(alarm.smartWake)
            if (caption.isNotEmpty()) Tag(text = caption, color = Palette.Teal)
        }
        Toggle(
            checked = alarm.enabled,
            description = "Alarm at $time",
            onChange = onToggle,
        )
    }
}

/** The time on wheels, weekday chips, smart wake, and save. An empty weekday set means the alarm rings once. */
@Composable
private fun AlarmEditor(
    existing: StrapAlarm,
    suggested: LocalTime?,
    onSave: (StrapAlarm) -> Unit,
) {
    var time by remember(existing.id) { mutableStateOf(existing.time) }
    var wheel by remember(existing.id) { mutableIntStateOf(0) }
    var days by remember(existing.id) { mutableStateOf(existing.weekdays) }
    var option by remember(existing.id) { mutableStateOf(smartWakeOption(existing.smartWake)) }
    val twentyFourHour = LocalTimeFormat.current.twentyFourHour

    key(wheel) { TimeWheel(time) { time = it } }
    if (suggested != null && suggested != time) {
        QuietButton("Use ${formatAlarmTime(suggested, twentyFourHour)}, a full night from your bedtime", color = Palette.Teal) {
            time = suggested
            wheel++
        }
    }
    Spacer(Modifier.height(Space.md))

    Text("Repeat", style = label(12.sp, Palette.Dim), modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        WEEK_ORDER.forEach { day ->
            DayToggle(day, day in days) { days = if (day in days) days - day else days + day }
        }
    }
    Text(
        if (days.isEmpty()) {
            "No days chosen. The alarm rings once, at the next time it comes round."
        } else {
            "Repeats ${describeDays(days).lowercase()}."
        },
        style = body(13.sp, Palette.Faint),
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
    )

    Spacer(Modifier.height(Space.lg))
    Text("Smart wake", style = label(12.sp, Palette.Dim), modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
    Segmented(
        options = listOf("Off", "15 min", "30 min"),
        selected = option,
        onSelect = { option = it },
    )
    Text(smartWakeLine(option), style = body(13.sp, Palette.Faint), modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
    Spacer(Modifier.height(Space.sm))

    PrimaryButton(
        text = "Save alarm",
        onClick = {
            onSave(
                StrapAlarm(
                    id = existing.id,
                    time = time,
                    weekdays = days,
                    smartWake = SMART_WAKE_OPTIONS[option],
                    enabled = existing.enabled,
                ),
            )
        },
    )
}

/** One weekday of a repeat, as a round button with its letter. Seven fit across any phone. */
@Composable
private fun DayToggle(day: DayOfWeek, on: Boolean, onToggle: () -> Unit) {
    val name = day.displayName(DayNameStyle.SHORT, defaultLocale())
    Box(
        Modifier
            .size(44.dp)
            .clip(Shapes.pill)
            .background(if (on) Palette.White else Palette.Inset)
            .toggleable(on, role = Role.Checkbox) { onToggle() }
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Text(day.displayName(DayNameStyle.NARROW, defaultLocale()), style = number(16.sp, if (on) Palette.BgBottom else Palette.Dim))
    }
}

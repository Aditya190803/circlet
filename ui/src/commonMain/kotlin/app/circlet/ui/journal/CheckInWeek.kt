package app.circlet.ui.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.DaySummary
import app.circlet.ui.design.DatePattern
import app.circlet.ui.design.Figure
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.Space
import app.circlet.ui.design.body
import app.circlet.ui.design.caps
import app.circlet.ui.design.decimal
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.narrowDay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** How many earlier days each line of the check-in shows. */
private const val DAYS_SHOWN = 7

/** One earlier day of the journal. [tagIds] is null when nothing was logged that day, which is not the same as a no. */
data class LoggedDay(val date: LocalDate, val tagIds: Set<String>?)

/** The days shown beside the lines when [date] is asked about, oldest first. */
internal fun daysBefore(date: LocalDate): List<LocalDate> = (DAYS_SHOWN downTo 1).map { date.minus(it, DateTimeUnit.DAY) }

/** What a line's dots say out loud. */
internal fun weekWords(tagId: String, week: List<LoggedDay>): String {
    val logged = week.mapNotNull { it.tagIds }
    return if (logged.isEmpty()) "Nothing logged in the last ${week.size} days" else "Yes on ${logged.count { tagId in it }} of the ${logged.size} days logged in the last ${week.size}"
}

/** What the day being asked about came to: its strain, then the sleep and recovery of the night after it. */
data class DayRecap(val day: DaySummary, val next: DaySummary)

@Composable
internal fun RecapPanel(date: LocalDate, recap: DayRecap?) {
    val recovery = recap?.next?.recovery?.score?.value
    Column(
        Modifier
            .fillMaxWidth()
            .clip(Shapes.control)
            .background(Palette.Well)
            .border(1.dp, Palette.WellEdge, Shapes.control)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text("${DatePattern("EEEE").format(date)} and the night after it", style = body(13.sp))
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            Figure(recap?.day?.strain?.score?.value?.decimal(), "Strain", Palette.Strain, modifier = Modifier.weight(1f))
            Figure(recap?.next?.sleep?.value?.timeAsleep?.hoursMinutes(), "Asleep", Palette.Sleep, modifier = Modifier.weight(1f))
            Figure(recovery?.let { "$it%" }, "Recovery", Palette.recovery(recovery), modifier = Modifier.weight(1f))
        }
    }
}

private val DayStep = 15.dp

/** Names the columns once: the earlier days, then no and yes. */
@Composable
internal fun AnswerHeader(week: List<LoggedDay>) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.weight(1f))
        // Sized to its column, so a larger text setting cannot push a letter off its dot.
        val letter = caps(11.sp, Palette.Faint).copy(fontSize = with(LocalDensity.current) { 11.dp.toSp() }, letterSpacing = 0.sp)
        for (day in week) Text(day.date.narrowDay(), style = letter, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(DayStep))
        Spacer(Modifier.width(10.dp))
        for (name in listOf("No", "Yes")) Text(name.uppercase(), style = caps(11.sp, Palette.Faint), textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(Space.touch))
    }
}

/** The earlier days of one behaviour: filled for a yes, a small mark for a no, an outline for a day with nothing logged. */
@Composable
internal fun WeekDots(tagId: String, week: List<LoggedDay>) {
    Row(Modifier.semantics { contentDescription = weekWords(tagId, week) }, verticalAlignment = Alignment.CenterVertically) {
        for (day in week) {
            Box(Modifier.width(DayStep).height(DayStep), contentAlignment = Alignment.Center) {
                val tags = day.tagIds
                when {
                    tags == null -> Box(Modifier.size(9.dp).border(1.dp, Palette.Ghost, Shapes.pill))
                    tagId in tags -> Box(Modifier.size(9.dp).clip(Shapes.pill).background(Palette.Teal))
                    else -> Box(Modifier.size(4.dp).clip(Shapes.pill).background(Palette.Mark))
                }
            }
        }
    }
}

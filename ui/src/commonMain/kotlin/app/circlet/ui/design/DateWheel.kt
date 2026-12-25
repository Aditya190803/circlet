package app.circlet.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.number
import kotlinx.datetime.onDay

/** The window the wheels turn behind, with [content]'s wheels side by side in it. */
@Composable
fun WheelWell(content: @Composable RowScope.() -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(WheelRow)
                .clip(Shapes.control)
                .background(Palette.Inset)
                .border(1.dp, Palette.WellEdge, Shapes.control),
        )
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/** The day [day] of a month, or its last day when the month is shorter. */
internal fun YearMonth.dayOrLast(day: Int): LocalDate = onDay(day.coerceAtMost(numberOfDays))

/** A date on day, month and year wheels. The day wheel holds only the days its month has. */
@Composable
fun DateWheel(date: LocalDate, years: IntRange, onChange: (LocalDate) -> Unit) {
    var shown by remember { mutableStateOf(date) }
    fun move(next: LocalDate) {
        shown = next
        onChange(next)
    }
    val months = remember { (1..12).map { DatePattern("MMM", defaultLocale()).format(LocalDate(2000, it, 1)) } }
    WheelWell {
        val days = YearMonth(shown.year, shown.month).numberOfDays
        key(days) {
            Wheel((1..days).map { "$it" }, shown.day - 1, "Day", width = 64.dp) { move(LocalDate(shown.year, shown.month, it + 1)) }
        }
        Wheel(months, shown.month.number - 1, "Month", width = 92.dp) { move(YearMonth(shown.year, it + 1).dayOrLast(shown.day)) }
        Wheel(years.map { "$it" }, (shown.year - years.first).coerceIn(0, years.count() - 1), "Year", width = 92.dp, loop = false) {
            move(YearMonth(years.first + it, shown.month).dayOrLast(shown.day))
        }
    }
}

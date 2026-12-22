package app.circlet.ui.plan

import app.circlet.ui.state.valueOrNull
import app.circlet.ui.design.label
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.zoneTotals
import app.circlet.ui.design.Card
import app.circlet.ui.design.Palette
import app.circlet.ui.design.caps
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.number
import app.circlet.ui.state.DayUiState
import app.circlet.ui.trends.currentWeekStart
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus

/** Time in the easier and the harder heart-rate zones since Monday, against the same days of last week. */
@Composable
fun WeekZonesCard(state: DayUiState) {
    val monday = currentWeekStart(state.date)
    val today = state.day.valueOrNull
    val days = state.earlier + listOfNotNull(today)
    val week = days.filter { it.date >= monday }
    val before = days.filter { it.date >= monday.minus(7, DateTimeUnit.DAY) && it.date <= state.date.minus(7, DateTimeUnit.DAY) }
    if (week.none { it.strain.score.present }) return
    val now = zoneTotals(week)
    val then = zoneTotals(before).takeIf { before.any { it.strain.score.present } }
    Card("Zones this week") {
        Row(Modifier.fillMaxWidth()) {
            ZoneTotal("Zones 1 to 3", now.first, then?.first, Modifier.weight(1f))
            ZoneTotal("Zones 4 and 5", now.second, then?.second, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ZoneTotal(name: String, minutes: Int, before: Int?, modifier: Modifier) {
    Column(modifier) {
        Text(name.uppercase(), style = caps(9.5.sp, Palette.Dim))
        Text(hoursMinutes(minutes), style = number(26.sp), modifier = Modifier.padding(top = 6.dp))
        if (before != null) Text("${hoursMinutes(before)} by this day last week", style = label(11.sp, Palette.Faint))
    }
}

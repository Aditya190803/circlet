package app.circlet.ui.workout

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.ui.design.DatePattern
import app.circlet.ui.design.Palette
import app.circlet.ui.design.body
import app.circlet.ui.design.decimal
import app.circlet.ui.design.label
import app.circlet.ui.design.number
import kotlinx.datetime.LocalDate

private const val STRAIN_MAX = 21f

/** A bar for each day of the last weeks, as high as its hardest activity, with the top of each week named. */
@Composable
internal fun WeekStrainChart(weeks: List<WeekStrain>, today: LocalDate, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val valueStyle = number(14.sp)
    val bar = Palette.Strain
    val best = Palette.Zones[4]
    val tick = Palette.Track
    val spoken = weeks.joinToString(". ") { week ->
        val top = week.hardest.filterNotNull().maxOrNull()
        "${weekTitle(week.start, today)}: ${if (top == null) "no strain" else "hardest ${top.decimal()}"}"
    }
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Strain by week. $spoken" }) {
        Text("Strain, the hardest activity of each day", style = body(13.sp))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (week in weeks) {
                val top = week.hardest.filterNotNull().maxOrNull()
                Column(Modifier.weight(1f)) {
                    Canvas(Modifier.fillMaxWidth().height(112.dp)) {
                        val gap = 2.5.dp.toPx()
                        val width = (size.width - gap * (week.hardest.size - 1)) / week.hardest.size
                        val room = size.height - 20.dp.toPx()
                        val round = CornerRadius(2.dp.toPx())
                        var named = false
                        week.hardest.forEachIndexed { index, strain ->
                            val x = index * (width + gap)
                            if (strain == null) {
                                if (index < week.elapsed) drawRect(tick, Offset(x, size.height - 2.dp.toPx()), Size(width, 2.dp.toPx()))
                                return@forEachIndexed
                            }
                            val height = (strain.toFloat() / STRAIN_MAX).coerceIn(0f, 1f) * room
                            val isTop = strain == top && !named
                            drawRoundRect(if (isTop) best else bar, Offset(x, size.height - height), Size(width, height), round)
                            if (isTop) {
                                named = true
                                val value = measurer.measure(strain.decimal(), valueStyle)
                                val left = (x + width / 2 - value.size.width / 2f).coerceIn(0f, (size.width - value.size.width).coerceAtLeast(0f))
                                drawText(value, topLeft = Offset(left, size.height - height - value.size.height - 1.dp.toPx()))
                            }
                        }
                    }
                    Text(
                        if (week == weeks.last()) "This week" else DatePattern("MMM d").format(week.start),
                        style = label(12.sp), maxLines = 1, modifier = Modifier.padding(top = 5.dp),
                    )
                }
            }
        }
    }
}

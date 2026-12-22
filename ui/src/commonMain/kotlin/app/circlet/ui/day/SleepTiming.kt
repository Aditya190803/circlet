package app.circlet.ui.day

import androidx.compose.ui.semantics.contentDescription
import app.circlet.ui.design.label
import app.circlet.core.DaySummary
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.drawText
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.narrowDay
import app.circlet.ui.stress.BandMinutes
import app.circlet.ui.stress.bandMinutes
import kotlinx.datetime.daysUntil
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.ui.design.Card
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.barDay
import app.circlet.ui.design.body
import app.circlet.ui.design.minuteLabel
import app.circlet.ui.design.minutesWords
import app.circlet.ui.design.number
import app.circlet.ui.state.DayUiState
import kotlin.math.roundToInt
import kotlin.time.Instant
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private const val NIGHTS = 5
private const val DAY_MINUTES = 24 * 60

/** One night on a clock that starts at noon, so an evening and the morning after it read in order. */
internal data class NightTimes(val date: LocalDate, val bed: Int, val wake: Int)

internal fun nightTimes(days: List<DaySummary>, zone: TimeZone): List<NightTimes> = days.mapNotNull { day ->
    val night = day.sleep.value ?: return@mapNotNull null
    fun fromNoon(at: Instant) = at.toLocalDateTime(zone).let { (it.hour * 60 + it.minute + DAY_MINUTES / 2) % DAY_MINUTES }
    val bed = fromNoon(night.start)
    val wake = fromNoon(night.end)
    NightTimes(day.date, bed, if (wake < bed) wake + DAY_MINUTES else wake)
}

/** Minutes between the earliest and latest of [times]. */
private fun spread(times: List<Int>): Int = times.max() - times.min()

/** The last five nights as bars from falling asleep to waking, against the average of both. */
@Composable
internal fun SleepTimingCard(state: DayUiState, day: DaySummary) {
    val format = LocalTimeFormat.current
    val nights = remember(state.history, day, format.zone) { nightTimes(state.earlier.takeLast(NIGHTS - 1) + day, format.zone) }
    if (nights.size < 2) return
    fun clock(fromNoon: Int) = minuteLabel((fromNoon + DAY_MINUTES / 2) % DAY_MINUTES, format.twentyFourHour)
    val usualBed = nights.map { it.bed }.average().roundToInt()
    val usualWake = nights.map { it.wake }.average().roundToInt()
    val measurer = rememberTextMeasurer()
    val times = number(9.5.sp, Palette.Dim)
    val days = label(10.sp, Palette.Faint)
    Card("Bed and wake times") {
        Canvas(
            Modifier.fillMaxWidth().height(200.dp).semantics {
                contentDescription = nights.joinToString(". ") { "${it.date.barDay()}: asleep ${clock(it.bed)}, awake ${clock(it.wake)}" }
            },
        ) {
            val top = 18.dp.toPx()
            val bottom = size.height - 34.dp.toPx()
            val first = nights.minOf { it.bed }
            val last = nights.maxOf { it.wake }
            fun y(minute: Int) = top + (bottom - top) * (minute - first) / (last - first).coerceAtLeast(1)
            val slot = size.width / nights.size
            val bar = 22.dp.toPx()
            for (usual in listOf(usualBed, usualWake)) {
                drawLine(
                    Palette.Ghost, Offset(0f, y(usual)), Offset(size.width, y(usual)), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                )
            }
            nights.forEachIndexed { index, night ->
                val centre = slot * (index + 0.5f)
                drawRoundRect(
                    Palette.Sleep.copy(alpha = if (index == nights.lastIndex) 1f else 0.55f),
                    Offset(centre - bar / 2, y(night.bed)), Size(bar, y(night.wake) - y(night.bed)), CornerRadius(6.dp.toPx()),
                )
                fun mark(text: String, at: Float, style: androidx.compose.ui.text.TextStyle) {
                    val laid = measurer.measure(text, style)
                    drawText(laid, topLeft = Offset(centre - laid.size.width / 2f, at))
                }
                mark(clock(night.bed), y(night.bed) - 15.dp.toPx(), times)
                mark(clock(night.wake), y(night.wake) + 2.dp.toPx(), times)
                mark(night.date.narrowDay(), size.height - 15.dp.toPx(), days)
            }
        }
        Text(
            "Usually ${clock(usualBed)} to ${clock(usualWake)}. Bedtime varied by ${minutesWords(spread(nights.map { it.bed }).toLong())} " +
                "and waking by ${minutesWords(spread(nights.map { it.wake }).toLong())}.",
            style = body(13.sp), modifier = Modifier.padding(top = 10.dp),
        )
    }
}

/** Share of the night, in percent, with stress above the low band, or null when too little of it was read. */
internal fun raisedShare(bands: BandMinutes?): Int? =
    bands?.takeIf { it.total >= 60 }?.let { ((it.medium + it.high) * 100.0 / it.total).roundToInt() }

/** Stress readings inside [day]'s night. The part before midnight sits on the day before. */
internal fun nightStress(day: DaySummary, before: DaySummary?): BandMinutes? {
    val night = day.sleep.value ?: return null
    val inside = (before?.stress?.timeline.orEmpty() + day.stress.timeline).filter { it.at >= night.start && it.at <= night.end }.sortedBy { it.at }
    return bandMinutes(inside).takeIf { it.total > 0 }
}

/** The night's stress for each day of [days] that follows another, oldest first. */
private fun usualRaised(days: List<DaySummary>): Double? =
    average(days.zipWithNext().mapNotNull { (before, day) -> raisedShare(nightStress(day, before)).takeIf { before.date.daysUntil(day.date) == 1 }?.toDouble() })

/** How calm the body was through the night, against the user's own nights. It describes the night and does not change the sleep score. */
@Composable
internal fun SleepStressCard(state: DayUiState, day: DaySummary) {
    val before = state.earlier.lastOrNull { it.date.daysUntil(day.date) == 1 }
    val bands = remember(day, before) { nightStress(day, before) }
    val share = raisedShare(bands) ?: return
    val usual = remember(state.history) { usualRaised(state.earlier.takeLast(31)) }
    Card("Sleep stress") {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$share%", style = number(30.sp))
            Text("  of the night above low stress", style = label(12.sp, Palette.Dim), modifier = Modifier.padding(bottom = 5.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().height(10.dp).clip(Shapes.pill), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for ((minutes, color) in listOf(bands!!.low to Palette.StressLow, bands.medium to Palette.StressMid, bands.high to Palette.StressHigh)) {
                if (minutes > 0) Box(Modifier.weight(minutes.toFloat()).fillMaxSize().background(color))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            when {
                usual == null -> "Low stress at night is when your body repairs best."
                share > usual + 8 -> "More than your usual ${usual.roundToInt()}%. Late food, alcohol, illness or a hard evening workout often do this."
                share < usual - 8 -> "Calmer than your usual ${usual.roundToInt()}%."
                else -> "In line with your usual ${usual.roundToInt()}%."
            },
            style = body(13.sp),
        )
    }
}

package app.circlet.ui.day

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.sp
import app.circlet.core.Confidence
import app.circlet.core.DaySummary
import app.circlet.core.SLEEP_DEBT_WINDOW_DAYS
import app.circlet.core.SleepNeed
import app.circlet.core.sleepDebtBalance
import app.circlet.core.sleepDebtChange
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.WeekBars
import app.circlet.ui.design.body
import app.circlet.ui.design.narrowDay
import app.circlet.ui.state.DayUiState
import java.time.Duration

private fun weekChanges(state: DayUiState, day: DaySummary) =
    (0 until SLEEP_DEBT_WINDOW_DAYS).map { index ->
        val date = day.date.minusDays((SLEEP_DEBT_WINDOW_DAYS - 1 - index).toLong())
        val summary = if (date == day.date) day else state.history.firstOrNull { it.date == date }
        date to summary?.sleepDebtChange()
    }

@Composable
internal fun HomeSleepDebt(state: DayUiState, day: DaySummary, onOpen: () -> Unit) {
    val debt = sleepDebtBalance(weekChanges(state, day).mapNotNull { it.second })
    val balance = debt.shortfall.value ?: return
    Card {
        StatRow(
            "Sleep debt",
            balance.debtDuration(),
            note = "Last 7 days · ${debt.trackedNights} of 7 nights tracked",
            onClick = onOpen,
        )
    }
}

@Composable
internal fun SleepDebtCard(state: DayUiState, day: DaySummary) {
    val week = weekChanges(state, day)
    val debt = sleepDebtBalance(week.mapNotNull { it.second })
    val daily = day.sleepDebtChange()
    val change = daily.value
    val previous = sleepDebtBalance(week.dropLast(1).mapNotNull { it.second }).shortfall.value ?: Duration.ZERO
    val repaid = change?.takeIf { it.isNegative }?.let { minOf(it.abs(), previous) } ?: Duration.ZERO
    val dailyLabel = when {
        !repaid.isZero -> "Debt repaid"
        change?.isNegative == true -> "Extra sleep"
        state.isToday -> "Today’s shortfall"
        else -> "Daily shortfall"
    }
    Card("Sleep debt") {
        StatRow(
            "7-day balance",
            debt.shortfall.value?.debtDuration(),
            note = "${debt.trackedNights} of 7 nights tracked",
            absent = debt.shortfall.absentReason,
        )
        StatRow(
            dailyLabel,
            (if (repaid.isZero) change?.abs() else repaid)?.debtDuration(),
            note = if (daily.confidence == Confidence.LOW && change != null) "Estimate against baseline sleep need" else null,
            absent = daily.absentReason,
        )
        if (debt.trackedNights > 0) {
            Divider()
            Text("+ adds debt · − repays debt", style = body(12.sp, Palette.Faint))
            var previousBalance = Duration.ZERO
            val changes = week.map { (_, change) ->
                change?.value?.let {
                    val next = maxOf(Duration.ZERO, previousBalance.plus(it))
                    val applied = next.minus(previousBalance)
                    previousBalance = next
                    applied
                }
            }
            val minutes = changes.map { it?.abs()?.toMinutes()?.toFloat() }
            WeekBars(
                values = minutes,
                labels = week.map { it.first.narrowDay() },
                max = (minutes.filterNotNull().maxOrNull() ?: 0f).coerceAtLeast(1f),
                colors = changes.map { if (it?.isNegative == true) Palette.Sleep.copy(alpha = 0.55f) else Palette.Sleep },
                compact = true,
                captions = changes.map { changeAmount ->
                    if (changeAmount == null) "" else signedMinutes(changeAmount)
                },
            )
        }
    }
}

@Composable
internal fun SleepTargetCard(need: SleepNeed, today: Boolean) {
    val breakdown = need.breakdown ?: return
    val format = LocalTimeFormat.current
    Card(if (today) "Tonight’s target" else "Evening target") {
        StatRow(
            "Baseline need",
            breakdown.baseline.value?.debtDuration(),
            note = if (breakdown.baseline.confidence == Confidence.LOW) "Estimated baseline" else null,
            absent = breakdown.baseline.absentReason,
        )
        StatRow("Debt before today’s naps", signedMinutes(breakdown.debt))
        StatRow("Strain adjustment", signedMinutes(breakdown.strain))
        StatRow("Nap credit", signedMinutes(breakdown.napCredit.negated()))
        val uncapped = breakdown.baseline.value?.plus(breakdown.debt)?.plus(breakdown.strain)?.minus(breakdown.napCredit)
        Divider()
        val capped = uncapped != null && (uncapped < Duration.ofHours(6) || uncapped > Duration.ofHours(11))
        StatRow("Target", need.duration.value?.debtDuration(), note = if (capped) "Target limited to 6–11 hours" else null)
        need.recommendedBedtime?.takeIf { today }?.let { StatRow("Bed by", format.time(it)) }
    }
}

private fun signedMinutes(duration: Duration): String {
    val minutes = duration.abs().toMinutes()
    return when {
        minutes == 0L -> "0m"
        duration.isNegative -> "−${minutes}m"
        else -> "+${minutes}m"
    }
}

private fun Duration.debtDuration(): String {
    val hours = toHours()
    val minutes = toMinutes() % 60
    return if (hours == 0L) "$minutes min" else "$hours h $minutes min"
}

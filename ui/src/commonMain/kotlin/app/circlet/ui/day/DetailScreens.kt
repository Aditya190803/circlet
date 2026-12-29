package app.circlet.ui.day

import app.circlet.core.Activity
import app.circlet.core.Steps
import app.circlet.core.Strain
import kotlinx.coroutines.flow.map
import kotlinx.datetime.plus
import androidx.compose.runtime.getValue
import app.circlet.core.Recovery
import app.circlet.ui.design.format
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import app.circlet.ui.design.Icon
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.caps
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.datetime.daysUntil
import app.circlet.core.AbsentReason
import app.circlet.core.DaySummary
import app.circlet.core.MetricKind
import app.circlet.core.MetricReference
import app.circlet.core.RecoveryDriver
import app.circlet.core.RecoveryDriverKind
import app.circlet.core.SkinTempFlag
import app.circlet.core.SkinTemperature
import app.circlet.core.celsius
import app.circlet.core.SleepSession
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import app.circlet.ui.design.AbsentDash
import app.circlet.ui.design.StatCell
import app.circlet.ui.design.StageBreakdown
import app.circlet.ui.design.Space
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.IconButton
import app.circlet.ui.design.Card
import app.circlet.ui.design.DivergingBar
import app.circlet.ui.design.Divider
import app.circlet.ui.design.EmptyState
import app.circlet.ui.design.ErrorState
import app.circlet.ui.design.Figure
import app.circlet.ui.design.GhostRow
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.HeroDial
import app.circlet.ui.design.Hypnogram
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.MetricRow
import app.circlet.ui.design.Palette
import app.circlet.ui.design.RangeBar
import app.circlet.ui.design.RangeLegend
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.TileRow
import app.circlet.ui.design.WeekBars
import app.circlet.ui.design.ZoneBars
import app.circlet.ui.design.body
import app.circlet.ui.design.dateTitle
import app.circlet.ui.design.decimal
import app.circlet.ui.design.RangeTag
import app.circlet.ui.design.forKind
import app.circlet.ui.design.rangeStatus
import app.circlet.ui.trends.digits
import app.circlet.ui.design.glyph
import app.circlet.ui.design.grouped
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.label
import app.circlet.ui.design.number
import app.circlet.ui.design.signedDeviation
import app.circlet.ui.design.words
import app.circlet.ui.design.ProgressSteps
import app.circlet.ui.state.BASELINE_NIGHTS
import app.circlet.ui.state.DayUiState
import app.circlet.ui.state.Loadable
import kotlin.math.abs

/**
 * Header plus the three states every detail screen shares.
 * [content] runs for a ready day; loading and failure are drawn here.
 */
@Composable
private fun DetailFrame(
    title: String,
    state: DayUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onShift: (Long) -> Unit,
    loadingCaption: String,
    action: (@Composable (DaySummary) -> Unit)? = null,
    content: @Composable ColumnScope.(DaySummary) -> Unit,
) {
    Column(Modifier.fillMaxSize().swipeDays(state.isToday, onShift)) {
        val ready = (state.day as? Loadable.Ready)?.value
        DayHeader(
            title, state.date, state.today, onBack, onShift,
            action = if (ready != null && action != null) ({ action(ready) }) else null,
        )
        ScreenColumn {
            when (val day = state.day) {
                Loadable.Loading -> {
                    HeroDial(loadingCaption, Glyph.Pulse, Palette.Track, null, "", null, "", loading = true)
                    repeat(2) {
                        Card {
                            Skeleton(Modifier.size(width = 140.dp, height = 14.dp))
                            Spacer(Modifier.height(18.dp))
                            Skeleton(Modifier.fillMaxWidth().height(14.dp))
                            Spacer(Modifier.height(12.dp))
                            Skeleton(Modifier.fillMaxWidth(0.6f).height(14.dp))
                        }
                    }
                }
                is Loadable.Failed -> ErrorState(day.message, onRetry)
                is Loadable.Ready -> content(day.value)
            }
        }
    }
}

/** A range bar and its legend for one reference. Draws nothing when the day has no reference for the metric. */
@Composable
private fun RangeBlock(ref: MetricReference?, value: Double?, accent: Color = Palette.Teal, judged: Boolean = false, format: (Double) -> String) {
    if (ref == null) return
    if (judged && value != null) RangeTag(rangeStatus(value, ref.personal, ref.kind.digits()), Modifier.padding(bottom = 6.dp))
    Spacer(Modifier.height(4.dp))
    RangeBar(value, ref.personal, ref.ideal, accent = accent)
    RangeLegend(ref.personal, ref.personalDays, ref.ideal, format, accent = accent)
}

/** "Avg of last 12 days" over the days before the selected one, or null with fewer than two. */
private fun <T : Any> DayUiState.typical(pick: (DaySummary) -> T?, format: (Double) -> String, toDouble: (T) -> Double): String? {
    val values = earlier.mapNotNull { day -> pick(day)?.let(toDouble) }
    return average(values)?.let { "avg of last ${values.size} days ${format(it)}" }
}

@Composable
fun SleepScreen(state: DayUiState, onBack: () -> Unit, onRetry: () -> Unit, onShift: (Long) -> Unit = {}, onOpenPlanner: () -> Unit = {}) {
    val editor = remember(state.date) { SleepEditor() }
    DetailFrame(
        "Sleep", state, onBack, onRetry, onShift, "Sleep performance",
        action = { day ->
            if (day.sleep.value != null) IconButton(Glyph.Edit, "Edit sleep", Palette.Dim) { editor.editing = true }
        },
    ) { day ->
        val sleep = day.sleep.value
        val performance = day.sleepPerformance.percent
        val percent = performance.value
        HeroDial(
            "Sleep performance", Glyph.Moon, Palette.Sleep, percent?.toString(), "%", percent?.div(100f),
            when {
                percent == null && (day.sleep.absentReason ?: performance.absentReason) == AbsentReason.NO_SLEEP ->
                    "No sleep found for this day. Wear the strap overnight and it shows here after the morning sync."
                percent == null ->
                    "${(performance.absentReason ?: AbsentReason.NOT_ENOUGH_DATA).words()}. Sleep shows here after the morning sync."
                percent >= 100 -> "You met your sleep need."
                percent >= 70 -> "You got most of the sleep you needed."
                else -> "You fell well short of your sleep need."
            },
        )
        Well {
            Contributor(Glyph.Moon, "Hours vs. needed", percent?.let { "$it%" }, level(percent?.toDouble(), 85.0, 70.0))
            Contributor(Glyph.Sync, "Sleep consistency", day.sleepConsistency.index.value?.let { "${it.decimal(0)}%" }, level(day.sleepConsistency.index.value, 80.0, 65.0))
            Contributor(Glyph.Clock, "Sleep efficiency", sleep?.efficiency?.value?.let { "$it%" }, level(sleep?.efficiency?.value?.toDouble(), 90.0, 80.0), last = true)
            LevelLegend()
        }
        SectionTitle(if (state.isToday) "Last night's sleep" else "The night before ${dateTitle(state.date, state.today)}")
        Text(
            if (state.isToday) "Today vs. prior 30 days" else "${dateTitle(state.date, state.today)} vs. prior 30 days",
            style = label(11.5.sp, Palette.Dim), modifier = Modifier.padding(bottom = 6.dp),
        )
        if (sleep != null) {
            NightCard(sleep)
        } else {
            Card("Sleep stages") {
                EmptyState(Glyph.Moon, "No sleep recorded", "Stages draw here after a night with the strap on, or add the night yourself.")
                Spacer(Modifier.height(Space.sm))
                SecondaryButton("Add sleep", glyph = Glyph.Plus) { editor.editing = true }
                RestoreSleepButton(state.date)
            }
        }
        if (sleep != null) {
            Card("Sleep statistics") {
                Row(Modifier.fillMaxWidth()) {
                    StatCell("Time in bed", sleep.timeInBed.hoursMinutes(), modifier = Modifier.weight(1f))
                    StatCell(
                        "Efficiency", sleep.efficiency.value?.toString(), "%",
                        absent = sleep.efficiency.absentReason, modifier = Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth()) {
                    StatCell("Fell asleep in", sleep.latency.inWholeMinutes.toString(), "min", modifier = Modifier.weight(1f))
                    val awake = sleep.wakeEvents.sumOf { it.duration.inWholeMinutes }
                    StatCell(
                        "Wake events", sleep.wakeEvents.size.toString(), if (awake > 0) "· $awake min" else "",
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth()) {
                    StatCell(
                        "Consistency", day.sleepConsistency.index.value?.decimal(0), "%",
                        absent = day.sleepConsistency.index.absentReason, modifier = Modifier.weight(1f),
                    )
                    StatCell(
                        "Respiratory rate", day.heart.respiratoryRate.breathsPerMinute.value?.decimal(), "rpm",
                        absent = day.heart.respiratoryRate.breathsPerMinute.absentReason, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Card("Sleep duration and target") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Figure(
                    sleep?.timeAsleep?.hoursMinutes(), "Asleep",
                    absent = day.sleep.absentReason, modifier = Modifier.weight(1f),
                )
                Figure(
                    day.sleepNeed.duration.value?.hoursMinutes(), "Tonight’s target", Palette.Sleep,
                    absent = day.sleepNeed.duration.absentReason, alignEnd = true,
                    modifier = Modifier.weight(1f),
                )
            }
            RangeBlock(day.references.forKind(MetricKind.SLEEP_DURATION), sleep?.timeAsleep?.inWholeMinutes?.toDouble(), Palette.Sleep) {
                hoursMinutes(it.toInt())
            }
        }
        NapsCard(day, state.date)
        SectionTitle(if (state.isToday) "Tonight" else "Sleep Need")
        SleepTargetCard(day.sleepNeed, state.isToday)
        if (state.isToday) SecondaryButton("Plan tonight", glyph = Glyph.Moon, onClick = onOpenPlanner)
        SleepDebtCard(state, day)
        if (sleep != null) SectionTitle("More About the Night")
        SleepTimingCard(state, day)
        SleepStressCard(state, day)
        if (sleep != null) HeartSettleCard(sleep, day.heart.resting.lowestAt)
        SectionTitle("Weekly Trends")
        Card("Sleep performance") {
            val week = state.week
            WeekBars(
                week.map { it.sleepPerformance.percent.value?.toFloat() }, week.dayLabels(), 100f,
                week.map { Palette.Sleep }, week.map { it.sleepPerformance.percent.value?.let { v -> "$v%" } ?: "" },
                dates = week.map { it.date },
                onOpen = { onShift(state.date.daysUntil(week[it].date).toLong()) },
            )
        }
        Card("Hours of sleep") {
            val week = state.week
            WeekBars(
                week.map { it.sleep.value?.timeAsleep?.inWholeMinutes?.toFloat() }, week.dayLabels(), 600f,
                week.map { Palette.Sleep }, week.map { it.sleep.value?.timeAsleep?.hoursMinutes() ?: "" },
                dates = week.map { it.date },
                onOpen = { onShift(state.date.daysUntil(week[it].date).toLong()) },
            )
        }
        SleepEditSheets(editor, day, state.date, state.earlier.lastOrNull { it.date == state.date.minus(1, DateTimeUnit.DAY) })
    }
}

/** The night itself: the scrubbable hypnogram over how its time split across the stages. */
@Composable
private fun NightCard(sleep: SleepSession) {
    if (sleep.epochs.isEmpty()) {
        Card("Sleep stages") {
            EmptyState(
                Glyph.Moon,
                "No stages for this night",
                "The strap has no readings from this night to stage it. It still counts toward your sleep totals and sleep debt.",
            )
        }
        return
    }
    Card("Sleep stages") {
        Hypnogram(sleep)
        Spacer(Modifier.height(18.dp))
        StageBreakdown(sleep)
    }
}

@Composable
fun RecoveryScreen(state: DayUiState, onBack: () -> Unit, onRetry: () -> Unit, onShift: (Long) -> Unit = {}) {
    DetailFrame("Recovery", state, onBack, onRetry, onShift, "Recovery") { day ->
        val recovery = day.recovery
        val score = recovery.score.value
        val calibrating = state.recoveryCalibrating
        HeroDial(
            "Recovery", Glyph.Pulse, Palette.recovery(score), score?.toString(), "%", score?.div(100f),
            when {
                score == null && calibrating ->
                    "Circlet is still learning your baseline. Recovery is scored from your heart rate variability, resting heart rate and sleep once it has a few nights to compare against."
                score == null ->
                    "${(recovery.score.absentReason ?: AbsentReason.NOT_ENOUGH_DATA).words()}. Recovery is scored each morning from your heart rate variability, resting heart rate and sleep."
                score >= 67 -> "You are well recovered. Your body is ready to take on strain today."
                score >= 34 -> "You are adequately recovered and can handle a moderate amount of strain."
                else -> "Your body is run down. Prioritise rest and keep strain light today."
            },
        )
        if (calibrating) {
            Card("Baseline") {
                StatRow(
                    "Nights", "${state.baselineNights} of $BASELINE_NIGHTS",
                    note = if (state.baselineNightsLeft == 1) "1 more night" else "${state.baselineNightsLeft} more nights",
                )
                ProgressSteps(state.baselineNights, BASELINE_NIGHTS, Palette.Teal)
                Spacer(Modifier.height(10.dp))
                Text(
                    "Each night with the strap on adds to your baseline. Until it is ready the score is provisional: it is worked out from this night and typical adult values, and it sharpens as your own normal takes shape.",
                    style = body(13.sp, Palette.Faint),
                )
            }
        }
        Well {
            val earlier = state.earlier.takeLast(30)
            fun base(pick: (DaySummary) -> Double?) = average(earlier.mapNotNull(pick))
            WellMetric(Glyph.Pulse, "Heart rate variability", day.heart.hrv.rmssdMs.value, base { it.heart.hrv.rmssdMs.value }, true) { it.decimal(0) }
            WellMetric(Glyph.Heart, "Resting heart rate", day.heart.resting.bpm.value?.toDouble(), base { it.heart.resting.bpm.value?.toDouble() }, false) { it.decimal(0) }
            WellMetric(Glyph.Lungs, "Respiratory rate", day.heart.respiratoryRate.breathsPerMinute.value, base { it.heart.respiratoryRate.breathsPerMinute.value }, null) { it.decimal() }
            WellMetric(Glyph.Moon, "Sleep performance", day.sleepPerformance.percent.value?.toDouble(), base { it.sleepPerformance.percent.value?.toDouble() }, true, last = true) { "${it.decimal(0)}%" }
            TrendLegend(if (state.isToday) "Today" else dateTitle(state.date, state.today))
        }
        DriversCard(recovery.drivers)
        Card("Recovery statistics") {
            MetricRow(
                "HRV", day.heart.hrv.rmssdMs, "ms",
                note = state.typical({ it.heart.hrv.rmssdMs.value }, { it.decimal(0) }) { it },
            ) { it.decimal(0) }
            RangeBlock(day.references.forKind(MetricKind.HRV), day.heart.hrv.rmssdMs.value, judged = true) { it.decimal(0) }
            Divider()
            MetricRow(
                "Resting heart rate", day.heart.resting.bpm, "bpm",
                note = state.typical({ it.heart.resting.bpm.value }, { it.decimal(0) }) { it.toDouble() },
            ) { it.toString() }
            RangeBlock(day.references.forKind(MetricKind.RESTING_HEART_RATE), day.heart.resting.bpm.value?.toDouble(), judged = true) { it.decimal(0) }
            Divider()
            MetricRow(
                "Respiratory rate", day.heart.respiratoryRate.breathsPerMinute, "rpm",
                note = state.typical({ it.heart.respiratoryRate.breathsPerMinute.value }, { it.decimal() }) { it },
            ) { it.decimal() }
            RangeBlock(
                day.references.forKind(MetricKind.RESPIRATORY_RATE),
                day.heart.respiratoryRate.breathsPerMinute.value,
                judged = true,
            ) { it.decimal() }
            Divider()
            MetricRow("Sleep performance", day.sleepPerformance.percent, "%") { it.toString() }
        }
        SkinTemperatureCard(day.skinTemperature)
        SectionTitle("Weekly Trends")
        Card("Recovery") {
            val week = state.week
            WeekBars(
                week.map { it.recovery.score.value?.toFloat() }, week.dayLabels(), 100f,
                week.map { Palette.recovery(it.recovery.score.value) }, week.map { it.recovery.score.value?.let { v -> "$v%" } ?: "" },
                dates = week.map { it.date },
                onOpen = { onShift(state.date.daysUntil(week[it].date).toLong()) },
            )
        }
        Card("Heart rate variability") {
            val week = state.week
            WeekBars(
                week.map { it.heart.hrv.rmssdMs.value?.toFloat() }, week.dayLabels(),
                (week.mapNotNull { it.heart.hrv.rmssdMs.value }.maxOrNull() ?: 100.0).toFloat() * 1.15f,
                week.map { Palette.Neutral }, week.map { it.heart.hrv.rmssdMs.value?.decimal(0) ?: "" },
                dates = week.map { it.date },
                onOpen = { onShift(state.date.daysUntil(week[it].date).toLong()) },
            )
        }
        Card("HRV in detail") {
            MetricRow("SDNN", day.heart.hrv.sdnnMs, "ms") { it.decimal(0) }
            Divider()
            StatRow(
                "LF / HF", day.heart.hrv.frequency?.lfHfRatio?.decimal(2),
                absent = if (day.heart.hrv.frequency == null) day.heart.hrv.rmssdMs.absentReason ?: AbsentReason.NOT_ENOUGH_DATA else null,
            )
        }
    }
}

/**
 * Skin temperature for the night. Degrees appear when they are known: WHOOP's own figure on an
 * imported night, or the reading a WHOOP 5.0 reports. On WHOOP 4.0 the night is shown as a deviation
 * in standard deviations of the user's own nights, because that strap reports uncalibrated counts.
 */
@Composable
private fun SkinTemperatureCard(skin: SkinTemperature?) {
    Card("Skin temperature") {
        if (skin == null) {
            Text(
                "No skin temperature for this night yet. It appears once the strap has recorded enough of a night's sleep.",
                style = body(13.sp, Palette.Faint),
            )
            return@Card
        }
        val celsius = skin.celsius
        if (celsius != null) {
            StatRow("Skin temperature", celsius.decimal(1), "°C")
            Spacer(Modifier.height(6.dp))
            Text(
                if (skin.importedCelsius != null) {
                    "As scored by WHOOP, from your imported history."
                } else {
                    "Measured by your strap over the warm part of the night, when the wrist was covered and settled."
                },
                style = body(12.sp, Palette.Faint),
            )
            if (skin.importedCelsius != null) return@Card
            Spacer(Modifier.height(12.dp))
        }
        val nights = "${skin.baselineNights} prior ${if (skin.baselineNights == 1) "night" else "nights"}"
        if (skin.flag == SkinTempFlag.NOT_ENOUGH_BASELINE) {
            Text(
                "Building your baseline: $nights so far. The comparison with your usual nights starts after seven.",
                style = body(13.sp, Palette.Faint),
            )
            if (celsius == null) Gen4Note()
            return@Card
        }
        val deviation = skin.deviation.value
        StatRow(
            "Versus your usual", deviation?.signedDeviation(), "SD",
            color = if (skin.flag == SkinTempFlag.ELEVATED) Palette.Warn else Palette.White,
            absent = if (deviation == null) skin.deviation.absentReason ?: AbsentReason.NOT_ENOUGH_DATA else null,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                deviation == null -> "No comparable reading for this night."
                skin.flag == SkinTempFlag.ELEVATED -> "Above your usual nights for two nights running, compared with $nights."
                else -> "Close to your usual nights, compared with $nights."
            },
            style = body(12.sp, Palette.Faint),
        )
        if (celsius == null) Gen4Note()
    }
}

@Composable
private fun Gen4Note() {
    Spacer(Modifier.height(6.dp))
    Text(
        "WHOOP 4.0 reports raw sensor counts, which WHOOP turns into degrees only on its servers. " +
            "Circlet will not guess a temperature, so it shows how tonight compares with your own nights.",
        style = body(12.sp, Palette.Faint),
    )
}

internal fun RecoveryDriverKind.label() = when (this) {
    RecoveryDriverKind.HRV -> "HRV"
    RecoveryDriverKind.RESTING_HEART_RATE -> "Resting heart rate"
    RecoveryDriverKind.SLEEP -> "Sleep"
    RecoveryDriverKind.RESPIRATORY_RATE -> "Respiratory rate"
}

/** The inputs behind the score, largest effect first, each as points added or taken. */
@Composable
fun DriversCard(drivers: List<RecoveryDriver>) {
    Card("What moved your recovery") {
        val scale = drivers.mapNotNull { it.contribution }.maxOfOrNull { abs(it) }?.coerceAtLeast(5.0) ?: 5.0
        drivers.sortedByDescending { abs(it.contribution ?: -1.0) }.forEachIndexed { i, driver ->
            if (i > 0) Divider()
            val points = driver.contribution
            Column(Modifier.padding(vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(driver.kind.label(), style = label())
                        driver.absentReason?.let { Text(it.words(), style = body(12.sp, Palette.Faint), modifier = Modifier.padding(top = 2.dp)) }
                    }
                    if (points == null) {
                        AbsentDash()
                    } else {
                        // U+2212 is the typographic minus, the same width as the plus beside it.
                        val sign = if (points >= 0) "+" else "−"
                        Text(
                            sign + abs(points).decimal(),
                            style = number(18.sp, if (points >= 0) Palette.RecoveryHigh else Palette.Danger),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                DivergingBar(points?.div(scale)?.toFloat(), Palette.RecoveryHigh, Palette.Danger, Modifier.fillMaxWidth())
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("Points each input added to or took from the score.", style = body(12.sp, Palette.Faint))
    }
}

@Composable
fun StrainScreen(
    state: DayUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onShift: (Long) -> Unit = {},
    onOpenActivity: (String) -> Unit = {},
    throughDay: @Composable () -> Unit = {},
) {
    DetailFrame("Strain", state, onBack, onRetry, onShift, "Day strain") { day ->
        val format = LocalTimeFormat.current
        val strain = day.strain.score.value
        val target = day.targetStrain.score
        HeroDial(
            "Strain", Glyph.Bolt, Palette.Strain, strain?.decimal(), "", strain?.div(21.0)?.toFloat(),
            when {
                strain == null ->
                    "${(day.strain.score.absentReason ?: AbsentReason.NOT_ENOUGH_DATA).words()}. Strain runs from 0 to 21 and climbs as your heart works harder through the day."
                strain >= 18 -> "All out. Your body took on a very heavy cardiovascular load."
                strain >= 14 -> "High strain. This level of load builds fitness."
                strain >= 10 -> "Moderate strain. Enough to maintain your fitness."
                else -> "Light strain. A restorative day for your body."
            },
            marker = target.value?.div(21.0)?.toFloat(),
            band = target.value?.let { ((it - 1.0) / 21.0).toFloat()..((it + 1.0) / 21.0).toFloat() },
        )
        Well {
            val zones = day.strain.zoneMinutes.takeIf { strain != null }?.minutes
            val earlier = state.earlier.takeLast(30)
            fun base(pick: (DaySummary) -> Double?) = average(earlier.mapNotNull(pick))
            fun low(d: DaySummary) = d.strain.zoneMinutes.minutes.let { it.getOrNull(1)?.plus(it.getOrNull(2) ?: 0)?.plus(it.getOrNull(3) ?: 0) }
            fun high(d: DaySummary) = d.strain.zoneMinutes.minutes.let { it.getOrNull(4)?.plus(it.getOrNull(5) ?: 0) }
            WellMetric(Glyph.Heart, "Heart rate zones 1-3", zones?.let { low(day) }?.toDouble(), base { low(it)?.toDouble() }, true) { hoursMinutes(it.toInt()) }
            WellMetric(Glyph.Heart, "Heart rate zones 4-5", zones?.let { high(day) }?.toDouble(), base { high(it)?.toDouble() }, true) { hoursMinutes(it.toInt()) }
            WellMetric(Glyph.Walk, "Steps", day.steps.count.value?.toDouble(), base { it.steps.count.value?.toDouble() }, true) { it.toInt().grouped() }
            WellMetric(Glyph.Flame, "Calories", day.calories.value?.toDouble(), base { it.calories.value?.toDouble() }, null, last = true) { it.toInt().grouped() }
            TrendLegend(if (state.isToday) "Today" else dateTitle(state.date, state.today))
        }
        Card(if (state.isToday) "Today's target" else "Target") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Figure(strain?.decimal(), "Day strain", absent = day.strain.score.absentReason, modifier = Modifier.weight(1f))
                Figure(
                    target.value?.decimal(), "Target", Palette.Strain,
                    absent = target.absentReason, alignEnd = true, modifier = Modifier.weight(1f),
                )
            }
            RangeBlock(day.references.forKind(MetricKind.STRAIN), strain, Palette.Strain) { it.decimal() }
            val goal = target.value
            if (strain != null && goal != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    if (strain >= goal) "Target reached. The notch on the dial marks it."
                    else "${(goal - strain).decimal()} to go. The notch on the dial marks the target your recovery suggests.",
                    style = body(13.sp, Palette.Faint),
                )
            }
        }
        SectionTitle(if (state.isToday) "Today's Activities" else "Activities")
        Column {
            if (day.activities.isEmpty()) GhostRow(Glyph.Bolt, "Activity", "Logged after ten minutes of raised heart rate")
            day.activities.forEach { activity ->
                val heart = listOfNotNull(
                    activity.averageHeartRateBpm.value?.let { "Avg $it" },
                    activity.maxHeartRateBpm.value?.let { "Max $it bpm" },
                    activity.calories.value?.let { "${it.grouped()} kcal" },
                )
                TileRow(
                    activity.strain.value?.decimal(), Palette.Strain, activity.sport.label(),
                    format.range(activity.start, activity.end), glyph = activity.sport.glyph(),
                    detail = heart.joinToString(" · ").ifEmpty { null },
                    onClick = { onOpenActivity(activity.id) },
                )
            }
        }
        SectionTitle(if (state.isToday) "How Today Built Up" else "How the Day Built Up")
        Card("Heart rate zones") {
            ZoneBars(day.strain.zoneMinutes.takeIf { strain != null })
        }
        throughDay()
        Card("Strain statistics") {
            MetricRow("Average heart rate", day.heart.averageBpm, "bpm") { it.toString() }
            Divider()
            MetricRow("Max heart rate", day.heart.maxBpm, "bpm") { it.toString() }
            Divider()
            MetricRow("Calories", day.calories, "kcal") { it.grouped() }
            Divider()
            MetricRow("Steps", day.steps.count, note = "Counted by this phone") { it.grouped() }
        }
        SectionTitle("Weekly Trends")
        Card("Strain") {
            val week = state.week
            WeekBars(
                week.map { it.strain.score.value?.toFloat() }, week.dayLabels(), 21f,
                week.map { Palette.Strain }, week.map { it.strain.score.value?.decimal() ?: "" },
                dates = week.map { it.date },
                onOpen = { onShift(state.date.daysUntil(week[it].date).toLong()) },
            )
        }
        Card("Steps") {
            val week = state.week
            WeekBars(
                week.map { it.steps.count.value?.toFloat() }, week.dayLabels(),
                (week.mapNotNull { it.steps.count.value }.maxOrNull() ?: 10_000).toFloat() * 1.15f,
                week.map { Palette.Strain }, week.map { it.steps.count.value?.grouped() ?: "" },
                dates = week.map { it.date },
                onOpen = { onShift(state.date.daysUntil(week[it].date).toLong()) },
            )
        }
        Card("Fitness") {
            MetricRow("VO2 max", day.vo2Max.mlPerKgMin, "ml/kg/min") { it.decimal() }
            RangeBlock(day.references.forKind(MetricKind.VO2_MAX), day.vo2Max.mlPerKgMin.value, Palette.Strain) { it.decimal() }
        }
    }
}

/** The recessed panel under a large dial that holds what fed the score, with a notch pointing up at the dial. */
@Composable
private fun Well(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(Shapes.card)
                .background(Palette.Well)
                .border(1.dp, Palette.WellEdge, Shapes.card)
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp),
            content = content,
        )
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-6).dp)
                .size(12.dp)
                .rotate(45f)
                .background(Palette.Well),
        )
    }
}

private enum class Level { POOR, SUFFICIENT, OPTIMAL }

private fun level(value: Double?, optimal: Double, sufficient: Double) = when {
    value == null -> null
    value >= optimal -> Level.OPTIMAL
    value >= sufficient -> Level.SUFFICIENT
    else -> Level.POOR
}

/** One contributor: glyph, name, a three-step Poor / Sufficient / Optimal bar, and the value. */
@Composable
private fun Contributor(glyph: Glyph, name: String, value: String?, level: Level?, last: Boolean = false) {
    Row(Modifier.fillMaxWidth().height(45.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(glyph, Palette.Faint, 20.dp)
        Spacer(Modifier.width(10.dp))
        Text(name.uppercase(), style = caps(10.sp), modifier = Modifier.weight(1f))
        Row(Modifier.width(64.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (step in Level.entries) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(Shapes.bar)
                        .background(if (step == level) step.color() else Palette.Track),
                )
            }
        }
        Box(Modifier.width(54.dp), contentAlignment = Alignment.CenterEnd) {
            if (value == null) AbsentDash() else Text(value, style = number(15.sp))
        }
    }
    if (!last) Divider()
}

private fun Level.color() = when (this) {
    Level.POOR -> Palette.Warn
    Level.SUFFICIENT -> Palette.Faint
    Level.OPTIMAL -> Palette.Teal
}

@Composable
private fun LevelLegend() {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(Shapes.chip)
            .background(Palette.Sunken)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        for ((i, step) in Level.entries.withIndex()) {
            if (i > 0) Spacer(Modifier.width(20.dp))
            Box(Modifier.align(Alignment.CenterVertically).size(width = 11.dp, height = 3.dp).clip(Shapes.bar).background(step.color()))
            Spacer(Modifier.width(7.dp))
            Text(step.name.lowercase().replaceFirstChar { it.uppercase() }, style = label(11.sp))
        }
    }
}

/** One input in the well: glyph, name, today's value with an arrow against the baseline, the baseline under it. */
@Composable
private fun WellMetric(
    glyph: Glyph,
    name: String,
    today: Double?,
    baseline: Double?,
    higherIsBetter: Boolean?,
    last: Boolean = false,
    format: (Double) -> String,
) {
    Row(Modifier.fillMaxWidth().height(57.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(glyph, Palette.Faint, 20.dp)
        Spacer(Modifier.width(10.dp))
        Text(name.uppercase(), style = caps(10.sp), modifier = Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            if (today == null) AbsentDash() else Text(format(today), style = number(15.sp))
            if (baseline != null) Text(format(baseline), style = number(10.sp, Palette.Dim))
        }
        Spacer(Modifier.width(8.dp))
        TrendMark(today, baseline, higherIsBetter)
    }
    if (!last) Divider()
}

@Composable
private fun TrendLegend(day: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(Shapes.chip)
            .background(Palette.Sunken)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrendMark(2.0, 1.0, true)
        Spacer(Modifier.width(3.dp))
        TrendMark(1.0, 2.0, true)
        Spacer(Modifier.width(8.dp))
        Text(day, style = label(11.sp, Palette.White))
        Text(" vs. last 30 days", style = label(11.sp, Palette.Dim))
    }
}

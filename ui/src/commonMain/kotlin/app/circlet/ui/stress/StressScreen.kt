package app.circlet.ui.stress

import app.circlet.ui.more.BreatheMode
import app.circlet.ui.design.Divider
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.format
import kotlinx.coroutines.flow.map
import app.circlet.ui.design.stressOnThree
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.circlet.core.AbsentReason
import app.circlet.core.Metric
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.day.stressWord
import app.circlet.ui.day.dayLabels
import app.circlet.ui.design.Card
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.HeroDial
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.StressTimeline
import app.circlet.ui.design.WeekBars
import app.circlet.ui.design.body
import app.circlet.ui.design.words
import app.circlet.ui.state.containerViewModel
import app.circlet.ui.design.DatePattern
import app.circlet.ui.design.configurationLocale
import kotlinx.datetime.LocalDate

/** Day stress: the score, when it rose, minutes per band, a way to bring it down, and the last seven days. */
@Composable
fun StressScreen(date: LocalDate, onBreathe: (BreatheMode) -> Unit = {}, onBack: () -> Unit) {
    val vm = containerViewModel { container, _ ->
        StressViewModel(container.metrics, container.time, date)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(date) { vm.select(date) }

    Column(Modifier.fillMaxSize()) {
        DetailHeader(
            title = "Stress",
            subtitle = DatePattern("EEE d MMM", configurationLocale()).format(date),
            onBack = onBack,
        )
        ScreenColumn {
            when (val s = state) {
                StressUiState.Loading -> {
                    Card(title = "Stress") { Skeleton(Modifier.fillMaxWidth().height(14.dp)) }
                    Card(title = "Time in band") { Skeleton(Modifier.fillMaxWidth().height(14.dp)) }
                }
                is StressUiState.Ready -> {
                    val score = s.score
                    val value = score.value
                    val bands = s.bands
                    val bandReason = if (bands == null) absentReason(score) else null

                    Card(title = "Stress") {
                        HeroDial(
                            caption = "Stress",
                            glyph = Glyph.Stress,
                            color = if (value == null) Palette.Faint else Palette.stress(value),
                            value = value?.let(::stressOnThree),
                            unit = "",
                            fraction = value?.let { (it / 100.0).toFloat() },
                            message = if (value == null) {
                                absentReason(score).words()
                            } else {
                                "${stressWord(value)}, on a scale from 0 to 3."
                            },
                        )
                    }

                    Card(title = "Timeline") {
                        StressTimeline(
                            points = s.timeline,
                            dayStart = s.dayStart,
                            spans = s.spans,
                            emptyText = if (value == null) absentReason(score).words() else "No samples recorded for this day.",
                        )
                    }

                    Card(title = "Time in band") {
                        StatRow(
                            name = "Low",
                            value = bands?.low?.toString(),
                            unit = "min",
                            color = Palette.StressLow,
                            absent = bandReason,
                        )
                        StatRow(
                            name = "Medium",
                            value = bands?.medium?.toString(),
                            unit = "min",
                            color = Palette.StressMid,
                            absent = bandReason,
                        )
                        StatRow(
                            name = "High",
                            value = bands?.high?.toString(),
                            unit = "min",
                            color = Palette.StressHigh,
                            absent = bandReason,
                        )
                        if (bands != null) {
                            Text(
                                "Counted from the timeline samples. Gaps longer than 10 minutes are not counted.",
                                style = body(13.sp, Palette.Faint),
                            )
                        }
                    }

                    Card(title = "Breathing sessions") {
                        ListRow("Increase relaxation", Glyph.Moon, "Slow breaths, longer out than in", onClick = { onBreathe(BreatheMode.RELAX) })
                        Divider()
                        ListRow("Increase alertness", Glyph.Bolt, "Quicker breaths, longer in than out", onClick = { onBreathe(BreatheMode.ENERGISE) })
                    }

                    Card(title = "This week") {
                        WeekBars(
                            values = s.week.map { day -> day.stress.score.value?.toFloat() },
                            labels = s.week.dayLabels(),
                            max = 100f,
                            colors = s.week.map { day ->
                                day.stress.score.value?.let { Palette.stress(it) } ?: Palette.Faint
                            },
                            captions = s.week.map { day ->
                                day.stress.score.value?.let(::stressOnThree) ?: "-"
                            },
                            dates = s.week.map { it.date },
                        )
                    }
                }
            }
        }
    }
}

/** Why a day has no stress. A score that is missing without a reason is treated as not enough data. */
private fun absentReason(score: Metric<Double>): AbsentReason =
    score.absentReason ?: AbsentReason.NOT_ENOUGH_DATA

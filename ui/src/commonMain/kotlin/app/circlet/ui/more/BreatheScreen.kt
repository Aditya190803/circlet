package app.circlet.ui.more

import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.Segmented
import app.circlet.ui.design.Space
import app.circlet.ui.design.MenuGroup
import app.circlet.ui.design.ToggleRow
import app.circlet.ui.design.body
import app.circlet.ui.design.label
import app.circlet.ui.design.number
import app.circlet.ui.design.KeepScreenOn
import app.circlet.ui.design.format
import app.circlet.ui.state.containerViewModel

/** Paced breathing with a circle that grows on the inhale and shrinks on the exhale. */
@Composable
fun BreatheScreen(mode: BreatheMode = BreatheMode.BALANCE, onBack: () -> Unit) {
    val vm = containerViewModel { container, _ -> BreatheViewModel(container.strap, container.time) }
    val ui by vm.ui.collectAsStateWithLifecycle()

    LaunchedEffect(vm, mode) { vm.setMode(mode) }
    KeepScreenOn(ui.running)

    Column(Modifier.fillMaxSize()) {
        DetailHeader("Breathe", onBack = onBack)
        ScreenColumn {
            if (ui.running) {
                Session(ui)
                PrimaryButton("Stop", danger = true, onClick = vm::stop)
            } else {
                if (ui.finished) Summary(ui)
                Card("Purpose") {
                    Segmented(listOf("Balance", "Relax", "Energise"), ui.mode.ordinal) { vm.setMode(BreatheMode.entries[it]) }
                    Spacer(Modifier.height(Space.sm))
                    Text(ui.mode.about(), style = body(13.sp))
                }
                Card("Pace") {
                    Segmented(
                        options = ui.mode.paces.map { "%.1f".format(it).removeSuffix(".0") },
                        selected = ui.paceIndex,
                        onSelect = vm::setPace,
                    )
                    Spacer(Modifier.height(Space.sm))
                    Text("Breaths per minute", style = body(12.sp, Palette.Faint))
                }
                Card("Length") {
                    Segmented(
                        options = BREATHE_MINUTES.map { "$it min" },
                        selected = ui.lengthIndex,
                        onSelect = vm::setLength,
                    )
                }
                MenuGroup(null) {
                    ToggleRow("Buzz the strap", ui.buzz, "On each change between in and out", onChange = vm::setBuzz)
                }
                PrimaryButton("Start", onClick = vm::start)
            }
        }
    }
}

private fun BreatheMode.about() = when (this) {
    BreatheMode.BALANCE -> "Even breaths in and out, to settle and focus."
    BreatheMode.RELAX -> "A longer breath out than in, to bring your heart rate down."
    BreatheMode.ENERGISE -> "Quicker breaths with a longer breath in, to feel more awake. Stop if you feel dizzy."
}

@Composable
private fun Session(ui: BreatheUi) {
    val phase = phaseAt(ui.elapsedMs, ui.breathsPerMin, ui.mode.inhaleShare)
    Card {
        Box(Modifier.fillMaxWidth().height(280.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val full = size.minDimension / 2
                drawCircle(Palette.CardLine, radius = full, style = Stroke(width = 2.dp.toPx()))
                drawCircle(Palette.Teal.copy(alpha = 0.55f), radius = full * (0.3f + 0.7f * phase.fill))
            }
            Text(
                if (phase.inhaling) "Breathe in" else "Breathe out",
                style = label(18.sp, Palette.White),
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(Space.sm))
        Text(formatRemaining(ui.remainingMs), style = number(40.sp), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Text("Remaining", style = label(12.sp), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.sm))
        Text(
            ui.bpm?.let { "$it bpm" } ?: "-- bpm",
            style = number(24.sp, Palette.Teal),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Summary(ui: BreatheUi) {
    Card("Done") {
        Text(
            if (ui.startBpm != null && ui.bpm != null) {
                "Heart rate went from ${ui.startBpm} to ${ui.bpm} BPM."
            } else {
                "The strap sent no heart rate during this session."
            },
            style = body(14.sp),
        )
    }
}

internal fun formatRemaining(ms: Long): String {
    val seconds = (ms + 999) / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

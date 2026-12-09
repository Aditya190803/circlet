package app.circlet.ui.more

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import app.circlet.core.StrapController
import app.circlet.core.StrapState
import app.circlet.core.SyncCounters
import app.circlet.core.SyncDiagnostics
import app.circlet.core.SyncOutcome
import app.circlet.ui.LocalMessenger
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Palette
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.Space
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.agoWords
import app.circlet.ui.design.body
import app.circlet.ui.state.containerViewModel
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

private const val SHOWN_LINES = 100

/** Saves the sync log to a file the user picks, telling them how it went. Null where there is no file picker. */
@Composable
internal expect fun rememberSaveLog(text: suspend () -> String): (() -> Unit)?

/** Counters and the newest log lines, read off the main thread. */
class DiagnosticsViewModel(
    strap: StrapController,
    private val diagnostics: SyncDiagnostics,
) : ViewModel() {
    val strapState: StateFlow<StrapState> = strap.state
    val counters = MutableStateFlow(SyncCounters())
    val lines = MutableStateFlow<List<String>>(emptyList())

    suspend fun refresh() {
        val (newCounters, newLines) = withContext(Dispatchers.IO) {
            diagnostics.counters() to diagnostics.recentLines(SHOWN_LINES)
        }
        counters.value = newCounters
        lines.value = newLines
    }

    suspend fun exportText(): String = withContext(Dispatchers.IO) { diagnostics.exportText() }
}

/** How the last history sync ended, how often each ending has happened, and the log behind it. */
@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val vm = containerViewModel { c, _ -> DiagnosticsViewModel(c.strap, c.diagnostics) }
    val strap by vm.strapState.collectAsState()
    val counters by vm.counters.collectAsState()
    val lines by vm.lines.collectAsState()

    LaunchedEffect(strap.sync.lastOutcomeAt, strap.sync.draining) { vm.refresh() }

    val save = rememberSaveLog { vm.exportText() }

    Column(Modifier.fillMaxSize()) {
        DetailHeader("Sync diagnostics", onBack = onBack)
        ScreenColumn {
            Card("Last sync") {
                val outcome = strap.sync.lastOutcome
                val at = strap.sync.lastOutcomeAt
                StatRow(
                    "Outcome",
                    outcome?.words() ?: "None yet",
                    color = if (outcome == null || outcome == SyncOutcome.COMPLETED) Palette.White else Palette.Warn,
                    note = at?.let { agoWords(it, Clock.System.now()) },
                )
            }
            Card("Counts") {
                StatRow("Completed", counters.completed.toString())
                Divider()
                StatRow("Stalled", counters.stalled.toString())
                Divider()
                StatRow("Disconnected", counters.disconnected.toString())
                Divider()
                StatRow("Ack failed", counters.ackFailed.toString())
                Divider()
                StatRow("Decode failed", counters.decodeFailed.toString())
                Divider()
                StatRow("Samples received", counters.samplesReceived.toString())
            }
            Card("Log") {
                if (lines.isEmpty()) {
                    Text("Nothing logged yet.", style = body(14.sp, Palette.Dim))
                } else {
                    Text(
                        lines.joinToString("\n"),
                        style = body(10.sp, Palette.Dim).copy(fontFamily = FontFamily.Monospace),
                    )
                }
                Spacer(Modifier.height(Space.sm))
                if (save != null) SecondaryButton("Save log", enabled = lines.isNotEmpty(), onClick = save)
            }
        }
    }
}

private fun SyncOutcome.words(): String = when (this) {
    SyncOutcome.COMPLETED -> "Completed"
    SyncOutcome.STALLED -> "Stalled"
    SyncOutcome.DISCONNECTED -> "Disconnected"
    SyncOutcome.ACK_FAILED -> "Ack failed"
    SyncOutcome.DECODE_FAILED -> "Decode failed"
}

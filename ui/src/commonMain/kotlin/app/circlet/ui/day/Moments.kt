package app.circlet.ui.day

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.circlet.core.MetricsRepository
import app.circlet.ui.design.Card
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.body
import app.circlet.ui.state.containerViewModel
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** A moment marked with a double tap on the strap, and the heart rate in that minute. */
data class Moment(val at: Instant, val bpm: Int?)

class MomentsViewModel(private val metrics: MetricsRepository, private val zone: () -> TimeZone) : ViewModel() {
    private val shown = MutableStateFlow<LocalDate?>(null)

    val state: StateFlow<List<Moment>> = shown.flatMapLatest { date ->
        if (date == null) return@flatMapLatest flowOf(emptyList())
        combine(metrics.observeMoments(date), metrics.observeDay(date)) { times, day ->
            times.map { at ->
                val clock = at.toLocalDateTime(zone())
                Moment(at, day.heartRateByMinute.getOrNull(clock.hour * 60 + clock.minute))
            }
        }.catch { emit(emptyList()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun show(date: LocalDate) {
        shown.value = date
    }
}

/** The day's marked moments. Nothing is drawn on a day without one. */
@Composable
fun MomentsCard(date: LocalDate) {
    val vm = containerViewModel { c, _ -> MomentsViewModel(c.metrics, c.time::zone) }
    LaunchedEffect(date) { vm.show(date) }
    val moments by vm.state.collectAsStateWithLifecycle()
    if (moments.isEmpty()) return
    val format = LocalTimeFormat.current
    Card("Marked moments") {
        for (moment in moments) StatRow(format.time(moment.at), moment.bpm?.toString(), "bpm", note = if (moment.bpm == null) "No heart rate in that minute" else null)
        Text("Marked with a double tap on your strap.", style = body(12.sp, Palette.Faint))
    }
}

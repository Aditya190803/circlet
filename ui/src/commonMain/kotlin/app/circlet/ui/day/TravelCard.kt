package app.circlet.ui.day

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.circlet.core.RecordShelf
import app.circlet.core.TimeSource
import app.circlet.core.TravelShift
import app.circlet.core.UserRecords
import app.circlet.core.travelShift
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.NoticeCard
import app.circlet.ui.design.barDay
import app.circlet.ui.design.decimal
import app.circlet.ui.state.containerViewModel
import app.circlet.ui.state.today
import kotlin.math.abs
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Notes the phone's time zone whenever it differs from the last one noted, and says what shift is still being adjusted to. */
class TravelViewModel(private val records: UserRecords, private val time: TimeSource) : ViewModel() {
    val shift: StateFlow<TravelShift?> = records.observe(RecordShelf.TIME_ZONE).map { stored ->
        travelShift(stored.zones(), time.now(), time.today())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun note() {
        viewModelScope.launch {
            val last = records.observe(RecordShelf.TIME_ZONE).first().zones().maxByOrNull { it.key }?.value
            if (last != time.zone()) records.put(RecordShelf.TIME_ZONE, time.today().toString(), time.zone().id)
        }
    }

    private fun Map<String, String>.zones(): Map<LocalDate, TimeZone> = entries.mapNotNull { (date, id) ->
        runCatching { LocalDate.parse(date) to TimeZone.of(id) }.getOrNull()
    }.toMap()
}

/** Shown for the days a body clock needs after a flight across zones. */
@Composable
fun TravelCard() {
    val vm = containerViewModel { c, _ -> TravelViewModel(c.records, c.time) }
    LifecycleResumeEffect(vm) {
        vm.note()
        onPauseOrDispose {}
    }
    val shift = vm.shift.collectAsStateWithLifecycle().value ?: return
    val east = shift.hours > 0
    val size = abs(shift.hours).let { if (it % 1.0 == 0.0) it.toInt().toString() else it.decimal() }
    NoticeCard(
        Glyph.Sunset, "$size hours ${if (east) "ahead of" else "behind"} your body clock",
        (if (east) "Get daylight in the morning and go to bed a little earlier each night." else "Get daylight in the late afternoon and stay up a little later each night.") +
            " Most people adjust by about ${shift.adjustedBy.barDay()}, so sleep and recovery may dip until then.",
    )
}

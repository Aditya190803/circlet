package app.circlet.ui.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.circlet.AppContainer
import app.circlet.core.MetricKind
import app.circlet.ui.state.today
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus

private const val RESTING_DAYS = 59

/** The user's zone bounds: the lowest heart rate of zones 1 to 5, then the top of zone 5. Null until they are known. */
class ZoneBoundsViewModel(container: AppContainer) : ViewModel() {
    private val today = container.time.today()

    val bounds: StateFlow<List<Int>?> = combine(
        container.profile.profile,
        container.metrics.observeTrend(MetricKind.RESTING_HEART_RATE, today.minus(RESTING_DAYS, DateTimeUnit.DAY), today).catch { emit(emptyList()) },
    ) { profile, resting ->
        val own = profile.customZones.sortedBy { it.index }
        if (own.size == 5) own.map { it.fromBpm } + own.last().untilBpm
        else container.zoneDefaults.bounds(profile, today, resting.mapNotNull { it.value.value })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Which zone [bpm] falls in, 0 below zone 1. */
internal fun zoneAt(bpm: Int, bounds: List<Int>): Int = bounds.take(5).count { bpm >= it }

/** The heart rates of [zone], such as "140–152 bpm"; open-ended at both ends of the scale. */
internal fun zoneBpm(zone: Int, bounds: List<Int>): String = when (zone) {
    0 -> "under ${bounds[0]} bpm"
    5 -> "${bounds[4]}+ bpm"
    else -> "${bounds[zone - 1]}–${bounds[zone] - 1} bpm"
}

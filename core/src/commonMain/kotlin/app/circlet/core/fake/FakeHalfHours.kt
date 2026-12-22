package app.circlet.core.fake

import app.circlet.core.DaySummary
import app.circlet.core.HALF_HOURS_PER_DAY
import app.circlet.core.MetricKind
import app.circlet.core.reading
import app.circlet.core.stressByHalfHour
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn

/** Demo half hours: the day's own total, shared out by how far heart rate sat above resting. */
internal fun fakeHalfHours(day: DaySummary, metric: MetricKind, zone: TimeZone): List<Double?> {
    if (metric == MetricKind.STRESS) return stressByHalfHour(day.stress.timeline, day.date.atStartOfDayIn(zone))
    val none = List<Double?>(HALF_HOURS_PER_DAY) { null }
    val total = day.reading(metric).value ?: return none
    val resting = day.heart.resting.bpm.value ?: return none
    val weights = day.heartRateByMinute.chunked(30).map { slot ->
        slot.filterNotNull().takeIf { it.isNotEmpty() }?.sumOf { (it - resting).coerceAtLeast(0) }
    }
    val whole = weights.sumOf { it ?: 0 }
    if (weights.size != HALF_HOURS_PER_DAY || whole == 0) return none
    var reached = 0
    return weights.map { weight ->
        if (weight == null) return@map null
        reached += weight
        total * (if (metric == MetricKind.STRAIN) reached else weight) / whole
    }
}

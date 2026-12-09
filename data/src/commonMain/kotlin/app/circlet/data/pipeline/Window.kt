package app.circlet.data.pipeline

import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

private val SLEEP_EDGE = LocalTime(18, 0)

/**
 * Local dates a sample can change.
 * A second belongs to its own calendar day, and also to the next day when it falls at or after
 * 18:00, because that day's inputs start at 18:00 the evening before.
 */
internal fun affectedDates(epochSeconds: Iterable<Long>, zone: TimeZone): Set<LocalDate> {
    val dates = LinkedHashSet<LocalDate>()
    for (epoch in epochSeconds) {
        val local = Instant.fromEpochSeconds(epoch).toLocalDateTime(zone)
        val date = local.date
        dates += date
        if (local.time >= SLEEP_EDGE) dates += date.plus(1, DateTimeUnit.DAY)
    }
    return dates
}

/** Inclusive epoch-second bounds: 18:00 on the previous local day through the last second of [date]. */
internal fun sampleWindow(date: LocalDate, zone: TimeZone): LongRange {
    val prev = date.minus(1, DateTimeUnit.DAY)
    val start = LocalDateTime(prev, SLEEP_EDGE).toInstant(zone).epochSeconds
    val endExclusive = date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone).epochSeconds
    return start until endExclusive
}

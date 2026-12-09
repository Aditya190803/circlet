package app.circlet.analytics.motion

import app.circlet.core.StepReading
import kotlin.math.roundToInt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus

private const val MINUTE_MS = 60_000L
private const val MIN_RESET_GAP_MS = 1_000L

/** A gap longer than this is not spread: the steps go to the minute of the later reading. */
private const val MAX_SPREAD_MINUTES = 60L

/**
 * Steps per epoch minute from a phone's cumulative step counter.
 *
 * Each reading after the first adds its rise over the one before to the minutes
 * from the earlier reading's minute to its own, split evenly. A counter that
 * drops after at least a second restarted from zero, so the new value is the rise.
 * Faster drops are timestamp jitter, not a reboot. Readings at the same instant
 * keep the highest count. The first reading only sets the baseline.
 */
fun phoneStepsPerMinute(readings: List<StepReading>): Map<Long, Double> {
    val ordered = readings.sortedBy { it.epochMs }.fold(ArrayList<StepReading>()) { kept, reading ->
        if (kept.isNotEmpty() && kept.last().epochMs == reading.epochMs) {
            if (reading.count > kept.last().count) kept[kept.lastIndex] = reading
        } else kept.add(reading)
        kept
    }
    val minutes = LinkedHashMap<Long, Double>()
    var before = ordered.firstOrNull() ?: return minutes
    for (after in ordered.drop(1)) {
        // Legacy recordings can put the next sensor event one millisecond before the previous one.
        if (after.count < before.count && after.epochMs - before.epochMs < MIN_RESET_GAP_MS) continue
        val rise = if (after.count >= before.count) after.count - before.count else after.count
        val first = before.epochMs.floorDiv(MINUTE_MS)
        before = after
        if (rise == 0L) continue
        val last = after.epochMs.floorDiv(MINUTE_MS)
        if (last - first > MAX_SPREAD_MINUTES) {
            minutes[last] = (minutes[last] ?: 0.0) + rise.toDouble()
        } else {
            val share = rise.toDouble() / (last - first + 1)
            for (minute in first..last) minutes[minute] = (minutes[minute] ?: 0.0) + share
        }
    }
    return minutes.entries.sortedBy { it.key }.associateTo(LinkedHashMap(minutes.size)) { it.key to it.value }
}

/**
 * The phone's step count for local [date], or null when [readings] cannot give one:
 * fewer than two readings, or none inside the day.
 */
fun phoneStepsOnDay(readings: List<StepReading>, zone: TimeZone, date: LocalDate): Int? {
    val start = date.atStartOfDayIn(zone).toEpochMilliseconds()
    val end = date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone).toEpochMilliseconds()
    if (readings.size < 2 || readings.none { it.epochMs in start until end }) return null
    val total = phoneStepsPerMinute(readings)
        .filterKeys { it * MINUTE_MS in start until end }
        .values.sum()
    return total.roundToInt()
}

package app.circlet.core

import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/**
 * One reading of the phone's cumulative step counter (Android TYPE_STEP_COUNTER).
 * [count] only grows until the phone restarts, then it begins again near zero.
 */
data class StepReading(val epochMs: Long, val count: Long)

/** Steps another app counted between two instants. */
data class StepSpan(val start: Instant, val end: Instant, val count: Long)

/** How many steps these readings add up to. A counter that drops started again from zero. */
fun List<StepReading>.risen(): Long = sortedBy { it.epochMs }.zipWithNext().sumOf { (before, after) ->
    if (after.count >= before.count) after.count - before.count else after.count
}

private const val SPAN_PIECE_MS = 30 * 60_000L

/**
 * The spans as a counter would have reported them, so another app's steps go through the same maths as this phone's.
 * A long span is reported every half hour, which spreads its steps evenly. Overlapping spans are cut to start where the last ended.
 */
fun List<StepSpan>.asReadings(): List<StepReading> {
    val readings = ArrayList<StepReading>()
    var total = 0L
    var reached = Long.MIN_VALUE
    for (span in sortedBy { it.start }) {
        val from = maxOf(span.start.toEpochMilliseconds(), reached)
        val until = span.end.toEpochMilliseconds()
        if (until <= from || span.count <= 0) continue
        readings += StepReading(from, total)
        val pieces = ((until - from + SPAN_PIECE_MS - 1) / SPAN_PIECE_MS).toInt()
        for (piece in 1..pieces) {
            readings += StepReading(from + (until - from) * piece / pieces, total + span.count * piece / pieces)
        }
        total += span.count
        reached = until
    }
    return readings
}

/** The on-disk form of [StepReading]: one `epochMs,count` line, in a file per local date. */
object StepCsv {
    fun fileName(date: LocalDate): String = "$date.csv"

    fun line(reading: StepReading): String = "${reading.epochMs},${reading.count}"

    /** Lines that are not two non-negative numbers are skipped, so a torn write loses one reading at most. */
    fun parse(lines: Sequence<String>): List<StepReading> = lines.mapNotNull { text ->
        val parts = text.split(',')
        if (parts.size != 2) return@mapNotNull null
        val epochMs = parts[0].trim().toLongOrNull() ?: return@mapNotNull null
        val count = parts[1].trim().toLongOrNull() ?: return@mapNotNull null
        if (epochMs < 0 || count < 0) null else StepReading(epochMs, count)
    }.toList()
}

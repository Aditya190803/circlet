package app.circlet.ui.day

import app.circlet.core.DaySummary
import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Where a dragged handle lands: on the nearest five minutes. The nudge buttons move by one. */
internal val SNAP = 5.minutes

/** The shortest stretch the two handles can mark. */
internal val SHORTEST = 10.minutes

/**
 * The stretch of time a sleep or nap editor draws, from [start] to [end]. No handle can go past
 * [latest], the present moment when the stretch runs into the future.
 */
internal data class EditSpan(val start: Instant, val end: Instant, val latest: Instant) {
    val length: Duration get() = end - start

    fun fraction(at: Instant): Float = ((at - start) / length).toFloat().coerceIn(0f, 1f)

    fun at(fraction: Float): Instant = start + length * fraction.coerceIn(0f, 1f).toDouble()

    /** Where a touch at [fraction] points, even off either end, so a move past the edge reads as held back. */
    fun reach(fraction: Float): Instant = start + length * fraction.toDouble()
}

/** Which end of the marked stretch a touch moves. */
internal enum class Handle { START, END }

/**
 * The night editor's stretch for the night that ends on [date]: 6 PM the evening before to 2 PM,
 * widened by an hour on whichever side [window] runs past, and stopping at [now].
 */
internal fun nightSpan(date: LocalDate, zone: TimeZone, now: Instant, window: Pair<Instant, Instant>): EditSpan {
    val prev = date.minus(1, DateTimeUnit.DAY)
    val from = LocalDateTime(prev.year, prev.month, prev.day, 18, 0).toInstant(zone)
    val to = LocalDateTime(date.year, date.month, date.day, 14, 0).toInstant(zone)
    return spanAround(from, to, now, window)
}

/** The nap editor's stretch on [date]: 8 AM to 10 PM, widened the same way and stopping at [now]. */
internal fun napSpan(date: LocalDate, zone: TimeZone, now: Instant, window: Pair<Instant, Instant>): EditSpan {
    val from = LocalDateTime(date.year, date.month, date.day, 8, 0).toInstant(zone)
    val to = LocalDateTime(date.year, date.month, date.day, 22, 0).toInstant(zone)
    return spanAround(from, to, now, window)
}

private fun spanAround(from: Instant, to: Instant, now: Instant, window: Pair<Instant, Instant>): EditSpan {
    val start = if (window.first < from) window.first - 1.hours else from
    val end = if (window.second > to) window.second + 1.hours else to
    return EditSpan(start, end, minOf(end, now))
}

/** [at] rounded to the nearest [snap]. */
internal fun snapped(at: Instant, snap: Duration = SNAP): Instant {
    val step = snap.inWholeSeconds
    return Instant.fromEpochSeconds((at.epochSeconds.toDouble() / step).roundToLong() * step)
}

/**
 * Whether [handle], moved to [at] from [window], sits on the furthest [moveHandle] lets it go:
 * the edge of the span or now on one side, the shortest window from the other handle on the other.
 */
internal fun touchesLimit(span: EditSpan, window: Pair<Instant, Instant>, handle: Handle, at: Instant): Boolean = when (handle) {
    Handle.START -> at <= span.start || at >= maxOf(span.start, minOf(window.second, span.latest) - SHORTEST)
    Handle.END -> at >= span.latest || at <= minOf(window.first + SHORTEST, span.latest)
}

/** The handle nearer to a touch at [fraction] of the span; between them, the nearer edge still wins. */
internal fun nearerHandle(span: EditSpan, window: Pair<Instant, Instant>, fraction: Float): Handle {
    val toStart = kotlin.math.abs(fraction - span.fraction(window.first))
    val toEnd = kotlin.math.abs(fraction - span.fraction(window.second))
    return if (toStart <= toEnd) Handle.START else Handle.END
}

/**
 * The window with [handle] moved to [to]: rounded to [snap], kept inside the span and before
 * [EditSpan.latest], and at least [SHORTEST] from the other handle. When the moved handle cannot
 * keep that gap on its own, the other one is pushed out to make it. A span too short to hold
 * [SHORTEST] leaves the window as it is, so a move never makes a window that saving would allow.
 */
internal fun moveHandle(
    span: EditSpan,
    window: Pair<Instant, Instant>,
    handle: Handle,
    to: Instant,
    snap: Duration = SNAP,
): Pair<Instant, Instant> {
    if (span.latest - span.start < SHORTEST) return window
    val rounded = snapped(to, snap)
    return when (handle) {
        Handle.START -> {
            val start = rounded.coerceIn(span.start, maxOf(span.start, minOf(window.second, span.latest) - SHORTEST))
            start to maxOf(window.second, start + SHORTEST).coerceAtMost(span.latest)
        }
        Handle.END -> {
            val end = rounded.coerceIn(minOf(window.first + SHORTEST, span.latest), span.latest)
            minOf(window.first, end - SHORTEST).coerceAtLeast(span.start) to end
        }
    }
}

/**
 * Heart rate for each minute of [span], read from the day summaries that cover it, null where there
 * is no reading. A night spans two local days, so the evening comes from the day before.
 */
internal fun heartRateAcross(span: EditSpan, zone: TimeZone, days: List<DaySummary>): List<Int?> {
    val byDate = days.associateBy { it.date }
    val minutes = span.length.inWholeMinutes.toInt()
    return List(minutes) { i ->
        val local = (span.start + i.minutes).toLocalDateTime(zone)
        byDate[local.date]?.heartRateByMinute?.getOrNull(local.hour * 60 + local.minute)
    }
}

package app.circlet.ui.workout

import app.circlet.core.Activity
import app.circlet.core.Sport
import app.circlet.ui.design.TimeFormat
import app.circlet.ui.design.label
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toJavaZoneId
import kotlinx.datetime.toLocalDateTime

/** Two selected activities can merge when the gap between them is at most this long. */
internal val MERGE_MAX_GAP: Duration = 10.minutes

internal fun newestFirst(activities: List<Activity>): List<Activity> =
    activities.sortedByDescending { it.start }

internal fun localDay(instant: Instant, zone: TimeZone): LocalDate = instant.toLocalDateTime(zone).date

/**
 * True when the selected activities form one run that can be merged: at least two, all on the same
 * local day, each within [MERGE_MAX_GAP] of the next, and no unselected activity of [day] starts
 * inside the run.
 */
internal fun canMerge(day: List<Activity>, selectedIds: Set<String>, zone: TimeZone): Boolean {
    val picked = day.filter { it.id in selectedIds }.sortedBy { it.start }
    if (picked.size < 2 || picked.size != selectedIds.size) return false
    if (picked.map { localDay(it.start, zone) }.toSet().size != 1) return false
    val adjacent = picked.zipWithNext().all { (a, b) ->
        (b.start - a.end).absoluteValue <= MERGE_MAX_GAP
    }
    if (!adjacent) return false
    val first = picked.first().start
    val last = picked.last().end
    return day.none { it.id !in selectedIds && it.start >= first && it.start < last }
}

/** "42 min" under an hour, "1 h 05 min" from an hour up. A reversed span reads as zero. */
internal fun durationText(start: Instant, end: Instant): String {
    val minutes = (end - start).inWholeMinutes.coerceAtLeast(0L)
    val hours = minutes / 60
    val rest = minutes % 60
    return if (hours == 0L) "$rest min" else "$hours h ${rest.toString().padStart(2, '0')} min"
}

/** "05:12" under an hour, "1:02:05" from an hour up. A negative elapsed time reads as zero. */
internal fun elapsedText(elapsed: Duration): String {
    val total = elapsed.inWholeSeconds.coerceAtLeast(0L)
    val hours = total / 3600
    val minutes = total % 3600 / 60
    val seconds = total % 60
    return if (hours == 0L) "%02d:%02d".format(minutes, seconds) else "%d:%02d:%02d".format(hours, minutes, seconds)
}

internal fun clockText(instant: Instant, format: TimeFormat): String {
    val pattern = if (format.twentyFourHour) "HH:mm" else "h:mm a"
    return DateTimeFormatter.ofPattern(pattern, Locale.US).format(instant.toJavaInstant().atZone(format.zone.toJavaZoneId()))
}

internal fun timeRange(start: Instant, end: Instant, format: TimeFormat): String =
    "${clockText(start, format)} - ${clockText(end, format)}"

/** Why an edited start and end cannot be saved. */
internal enum class TimeProblem { END_NOT_AFTER_START, END_IN_FUTURE, SPAN_OVER_A_DAY }

internal fun timeProblem(start: Instant, end: Instant, now: Instant): TimeProblem? = when {
    end <= start -> TimeProblem.END_NOT_AFTER_START
    end > now -> TimeProblem.END_IN_FUTURE
    end - start > 24.hours -> TimeProblem.SPAN_OVER_A_DAY
    else -> null
}

internal fun TimeProblem.sentence(): String = when (this) {
    TimeProblem.END_NOT_AFTER_START -> "The end must be after the start."
    TimeProblem.END_IN_FUTURE -> "The end cannot be in the future."
    TimeProblem.SPAN_OVER_A_DAY -> "A workout cannot run longer than 24 hours."
}

/** Sports whose label contains [query], ignoring case and surrounding spaces. A blank query keeps all. */
internal fun filterSports(query: String): List<Sport> {
    val wanted = query.trim()
    if (wanted.isEmpty()) return Sport.entries.toList()
    return Sport.entries.filter { it.label().contains(wanted, ignoreCase = true) }
}

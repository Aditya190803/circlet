package app.circlet.ui.day

import app.circlet.core.ADDED_NAP_ID_PREFIX
import app.circlet.core.AddedNap
import app.circlet.core.SleepEdit
import app.circlet.core.SleepSession
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant

private val DEFAULT_NIGHT = 8.hours
private val DEFAULT_NAP = 30.minutes

// Android's own Instant.truncatedTo, so edits keep the platform's rounding (Android 12 differs before 1970).
internal expect fun Instant.truncateToMinutes(): Instant

internal expect fun Instant.truncateToSeconds(): Instant

/**
 * Where the bed and wake steppers start: the detected night, or an 11 PM to 7 AM night
 * ending on [date], pulled back so the wake is not after [now].
 */
internal fun suggestedSleepWindow(
    date: LocalDate,
    zone: TimeZone,
    now: Instant,
    detected: SleepSession?,
): Pair<Instant, Instant> {
    if (detected != null) return detected.start.truncateToMinutes() to detected.end.truncateToMinutes()
    val usual = LocalDateTime(date.year, date.month, date.day, 7, 0).toInstant(zone)
    val wake = minOf(usual, now.truncateToMinutes())
    val prev = date.minus(1, DateTimeUnit.DAY)
    val bed = if (wake == usual) LocalDateTime(prev.year, prev.month, prev.day, 23, 0).toInstant(zone) else wake - DEFAULT_NIGHT
    return bed to wake
}

internal fun SleepEdit?.withWindow(start: Instant, end: Instant): SleepEdit =
    (this ?: SleepEdit()).copy(start = start, end = end, deleted = false)

internal fun SleepEdit?.withMainRemoved(): SleepEdit =
    (this ?: SleepEdit()).copy(start = null, end = null, deleted = true)

internal fun SleepEdit?.withDetectedMain(): SleepEdit =
    (this ?: SleepEdit()).copy(start = null, end = null, deleted = false)

internal fun SleepEdit?.withNap(start: Instant, counted: Boolean): SleepEdit {
    val edit = this ?: SleepEdit()
    val second = start.truncateToSeconds()
    return edit.copy(rejectedNaps = if (counted) edit.rejectedNaps - second else edit.rejectedNaps + second)
}

/** True when the night has been changed from what was detected. */
internal val SleepEdit?.changesMain: Boolean get() = this != null && (deleted || window != null)

/**
 * Where the nap steppers start: 2 PM to 2:30 PM on [date], pulled back so the nap does not end after [now].
 */
internal fun suggestedNapWindow(date: LocalDate, zone: TimeZone, now: Instant): Pair<Instant, Instant> {
    val usual = LocalDateTime(date.year, date.month, date.day, 14, 30).toInstant(zone)
    val end = minOf(usual, now.truncateToMinutes())
    return end - DEFAULT_NAP to end
}

internal fun SleepEdit?.withAddedNap(nap: AddedNap): SleepEdit {
    val edit = this ?: SleepEdit()
    return edit.copy(addedNaps = (edit.addedNaps + nap).sortedBy { it.start })
}

internal fun SleepEdit?.withoutAddedNap(nap: AddedNap): SleepEdit {
    val edit = this ?: SleepEdit()
    return edit.copy(addedNaps = edit.addedNaps - nap)
}

/** What the naps card lists: detected naps still counted, naps the user added, and detected naps the user rejected. */
internal data class NapRows(
    val detected: List<SleepSession>,
    val added: List<AddedNap>,
    val rejected: List<Instant>,
) {
    val isEmpty: Boolean get() = detected.isEmpty() && added.isEmpty() && rejected.isEmpty()
}

/**
 * Splits [naps] by [edit]. The edit is the newer of the two: the day's naps are only scored again
 * after a save, so a nap rejected or removed a moment ago is still in [naps] and must not be listed twice.
 */
internal fun napRows(naps: List<SleepSession>, edit: SleepEdit?): NapRows {
    val rejected = edit?.rejectedNaps.orEmpty()
    val rejectedSeconds = rejected.map { it.epochSeconds }.toSet()
    val added = edit?.addedNaps.orEmpty().sortedBy { it.start }
    val detected = naps.filter { nap ->
        !nap.id.startsWith(ADDED_NAP_ID_PREFIX) &&
            nap.start.epochSeconds !in rejectedSeconds &&
            added.none { it.start < nap.end && nap.start < it.end }
    }
    return NapRows(detected, added, rejected.sorted())
}


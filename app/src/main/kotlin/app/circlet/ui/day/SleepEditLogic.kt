package app.circlet.ui.day

import app.circlet.core.SleepEdit
import app.circlet.core.SleepSession
import kotlin.time.Duration.Companion.hours
import java.time.temporal.ChronoUnit
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant

private val DEFAULT_NIGHT = 8.hours

// Android's own Instant.truncatedTo, so edits keep the platform's rounding (Android 12 differs before 1970).
internal fun Instant.truncateToMinutes(): Instant = toJavaInstant().truncatedTo(ChronoUnit.MINUTES).toKotlinInstant()

private fun Instant.truncateToSeconds(): Instant = toJavaInstant().truncatedTo(ChronoUnit.SECONDS).toKotlinInstant()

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

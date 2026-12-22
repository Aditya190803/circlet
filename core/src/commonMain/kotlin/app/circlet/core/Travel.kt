package app.circlet.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.offsetAt
import kotlinx.datetime.plus

/** Shifts smaller than this are absorbed in a night or two and are not worth a word. */
private const val SHIFT_WORTH_NOTING_H = 2.0

/** A body clock moves by roughly an hour a day going east and an hour and a half going west. */
private const val EAST_HOURS_A_DAY = 1.0
private const val WEST_HOURS_A_DAY = 1.5

/** A recent change of time zone. [hours] is positive going east; [adjustedBy] is when the body clock should have caught up. */
data class TravelShift(val hours: Double, val since: LocalDate, val adjustedBy: LocalDate)

/**
 * The shift the user is still adjusting to on [today], from the zones recorded by the date each began.
 * Null at home, after a small shift, or once enough days have passed.
 */
fun travelShift(zones: Map<LocalDate, TimeZone>, now: Instant, today: LocalDate): TravelShift? {
    val changes = zones.entries.sortedBy { it.key }
    if (changes.size < 2) return null
    val (since, zone) = changes.last()
    val before = changes[changes.size - 2].value
    val hours = (zone.offsetAt(now).totalSeconds - before.offsetAt(now).totalSeconds) / 3600.0
    // The long way round is the short way in the other direction.
    val shift = if (hours > 12) hours - 24 else if (hours < -12) hours + 24 else hours
    if (abs(shift) < SHIFT_WORTH_NOTING_H) return null
    val days = ceil(abs(shift) / if (shift > 0) EAST_HOURS_A_DAY else WEST_HOURS_A_DAY).toInt()
    val adjusted = since.plus(days, DateTimeUnit.DAY)
    return if (today > adjusted) null else TravelShift(shift, since, adjusted)
}

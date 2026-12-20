package app.circlet.core

import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * The user's correction to one night.
 *
 * [start] and [end] replace the detected main sleep window together; both are null when the
 * detected window stands. [deleted] removes the main sleep. [rejectedNaps] are the start
 * instants of detected naps the user does not count. [addedNaps] are naps the user logged
 * that the strap did not find.
 */
data class SleepEdit(
    val start: Instant? = null,
    val end: Instant? = null,
    val deleted: Boolean = false,
    val rejectedNaps: Set<Instant> = emptySet(),
    val addedNaps: List<AddedNap> = emptyList(),
) {
    val window: Pair<Instant, Instant>?
        get() = if (!deleted && start != null && end != null) start to end else null

    val isEmpty: Boolean get() = window == null && !deleted && rejectedNaps.isEmpty() && addedNaps.isEmpty()
}

/** A nap the user logged by hand, from [start] to [end]. */
data class AddedNap(val start: Instant, val end: Instant)

/** The [SleepSession.id] prefix of a nap session built from an [AddedNap], so a screen can tell it from a detected one. */
const val ADDED_NAP_ID_PREFIX = "added-nap-"

/** The [SleepSession.id] prefix of a night kept as the user entered it, because the readings could not stage it. */
const val ENTERED_SLEEP_ID_PREFIX = "entered-"

/** True for a session built from the user's own times rather than from strap readings. */
val SleepSession.isEntered: Boolean
    get() = id.startsWith(ADDED_NAP_ID_PREFIX) || id.startsWith(ENTERED_SLEEP_ID_PREFIX)

/** The longest nap the user can log; anything longer is a night and goes through the sleep window. */
val MAX_ADDED_NAP = 4.hours

/**
 * Why [start] and [end] cannot be a sleep window, as a sentence safe to show.
 * Null when the window is usable: the wake is after the bed time, not after [now],
 * and the night is shorter than 24 hours.
 */
fun rejectedSleepWindow(start: Instant, end: Instant, now: Instant): String? {
    if (end <= start) return "Wake time has to be after bed time."
    if (end > now) return "Wake time cannot be in the future."
    if (end - start >= 24.hours) return "Sleep has to be shorter than 24 hours."
    return null
}

/**
 * Why a nap from [start] to [end] cannot be logged, as a sentence safe to show, or null when it can.
 * It has to end after it starts, not after [now], last at most [MAX_ADDED_NAP], and not overlap
 * a nap in [others] or the night from [night].
 */
fun rejectedNap(
    start: Instant,
    end: Instant,
    now: Instant,
    others: List<AddedNap> = emptyList(),
    night: Pair<Instant, Instant>? = null,
): String? {
    if (end <= start) return "The nap has to end after it starts."
    if (end > now) return "The nap cannot end in the future."
    if (end - start > MAX_ADDED_NAP) return "A nap can be at most 4 hours. Log a longer sleep as the night."
    if (others.any { start < it.end && it.start < end }) return "This overlaps a nap you already added."
    if (night != null && start < night.second && night.first < end) return "This overlaps the night’s sleep."
    return null
}

/** Every reason [edit] cannot be saved at [now], or null when it can. */
fun rejectedSleepEdit(edit: SleepEdit, now: Instant): String? {
    edit.window?.let { (start, end) -> rejectedSleepWindow(start, end, now)?.let { return it } }
    edit.addedNaps.forEachIndexed { i, nap ->
        rejectedNap(nap.start, nap.end, now, edit.addedNaps.take(i), edit.window)?.let { return it }
    }
    return null
}

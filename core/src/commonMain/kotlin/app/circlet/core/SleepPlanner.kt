package app.circlet.core

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Efficiencies outside this range say more about a broken night than about how the user sleeps. */
private val USABLE_EFFICIENCY = 60.0..100.0

/** The id of the one alarm the planner sets, so planning again moves it instead of adding another. */
const val PLANNER_ALARM_ID = "planner"

/**
 * One planned night. [asleep] is the sleep the goal asks for. [bedtime] leaves room for the time the
 * user usually lies awake; [efficiencyPercent] is what that room came from, or null when it is not known.
 */
data class SleepPlan(val bedtime: Instant, val wake: Instant, val asleep: Duration, val efficiencyPercent: Double?)

/** The next time the clock reads [minuteOfDay] after [now]. */
fun nextClock(minuteOfDay: Int, now: Instant, zone: TimeZone): Instant {
    val today = now.toLocalDateTime(zone).date
    val at = today.atTime(minuteOfDay / 60, minuteOfDay % 60).toInstant(zone)
    return if (at > now) at else today.plus(1, DateTimeUnit.DAY).atTime(minuteOfDay / 60, minuteOfDay % 60).toInstant(zone)
}

/** When to be in bed to sleep [goal]'s share of [need] by [wake]. [efficiencies] are recent nights, in percent. */
fun planSleep(wake: Instant, need: Duration, goal: SleepGoal, efficiencies: List<Double>): SleepPlan {
    val usable = efficiencies.filter { it in USABLE_EFFICIENCY }.sorted()
    val usual = if (usable.isEmpty()) null else usable[usable.size / 2]
    val asleep = (need.inWholeMilliseconds * goal.share).toLong().milliseconds
    val inBed = (asleep.inWholeMilliseconds / ((usual ?: 100.0) / 100.0)).toLong().milliseconds
    return SleepPlan(wake - inBed, wake, asleep, usual)
}

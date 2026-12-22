package app.circlet.core

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

private val STEPS_ALONG = listOf(1, 7, 14, 30, 50, 100, 150, 200, 300, 365, 500, 750, 1_000, 1_500, 2_000)

/** A running total against the marks worth noticing. [reached] is the last one passed, or null before the first. */
data class Milestone(val total: Int, val reached: Int?, val next: Int?)

fun milestone(total: Int): Milestone =
    Milestone(total, STEPS_ALONG.lastOrNull { it <= total }, STEPS_ALONG.firstOrNull { it > total })

/** Days in a row in [dates], ending today or yesterday: a day that is not over yet does not break a streak. */
fun dayStreak(dates: Set<LocalDate>, today: LocalDate): Int {
    var day = if (today in dates) today else today.minus(1, DateTimeUnit.DAY)
    var count = 0
    while (day in dates) {
        count++
        day = day.minus(1, DateTimeUnit.DAY)
    }
    return count
}

/** The longest run of days in a row in [dates]. */
fun longestStreak(dates: Set<LocalDate>): Int = dates.filter { it.minus(1, DateTimeUnit.DAY) !in dates }
    .maxOfOrNull { start -> generateSequence(start.toEpochDays()) { it + 1 }.takeWhile { LocalDate.fromEpochDays(it) in dates }.count() } ?: 0

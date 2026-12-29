package app.circlet.ui.workout

import app.circlet.core.Activity
import app.circlet.core.Sport
import app.circlet.ui.design.DatePattern
import app.circlet.ui.design.minutesWords
import app.circlet.ui.trends.currentWeekStart
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

private const val DAYS_IN_WEEK = 7
private const val WEEKS_DRAWN = 4

/** The activities of one Monday-to-Sunday week, newest day first. */
data class ActivityWeek(val start: LocalDate, val days: List<ActivityDay>) {
    val activities: List<Activity> get() = days.flatMap { it.activities }
}

/** The hardest activity of each day of a week, Monday first; null where there was none with a strain. [elapsed] days have begun. */
data class WeekStrain(val start: LocalDate, val hardest: List<Double?>, val elapsed: Int)

/** [days] cut into weeks, in the order given. A null [sport] keeps every activity. */
internal fun weeksOf(days: List<ActivityDay>, sport: Sport?): List<ActivityWeek> =
    days.map { day -> day.copy(activities = day.activities.filter { sport == null || it.sport == sport }) }
        .filter { it.activities.isNotEmpty() }
        .groupBy { currentWeekStart(it.date) }
        .map { (start, found) -> ActivityWeek(start, found) }

/** Every sport in the list, the most frequent first. */
internal fun sportsByCount(days: List<ActivityDay>): List<Sport> {
    val counts = days.flatMap { it.activities }.groupingBy { it.sport }.eachCount()
    return counts.keys.sortedWith(compareByDescending<Sport> { counts[it] }.thenBy { it.ordinal })
}

/** "This week", "Last week", then the dates it covers, with the year once it is not this one. */
internal fun weekTitle(start: LocalDate, today: LocalDate): String {
    val current = currentWeekStart(today)
    if (start == current) return "This week"
    if (start == current.minus(1, DateTimeUnit.WEEK)) return "Last week"
    val end = start.plus(DAYS_IN_WEEK - 1, DateTimeUnit.DAY)
    val pattern = DatePattern("MMM d")
    val until = if (end.month == start.month) "${end.day}" else pattern.format(end)
    return "${pattern.format(start)} to $until" + if (end.year == today.year) "" else ", ${end.year}"
}

/** Strain does not add up across activities, so a week is summed as how many and how long. */
internal fun weekTotal(activities: List<Activity>): String {
    val minutes = activities.sumOf { (it.end - it.start).inWholeMinutes.coerceAtLeast(0L) }
    return "${activities.size} ${if (activities.size == 1) "activity" else "activities"}, ${minutesWords(minutes)}"
}

internal fun rowDay(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.minus(1, DateTimeUnit.DAY) -> "Yesterday"
    else -> DatePattern("EEE d").format(date)
}

/** The four weeks up to [today] for the chart, oldest first. */
internal fun strainWeeks(weeks: List<ActivityWeek>, today: LocalDate): List<WeekStrain> {
    val byDate = weeks.flatMap { it.days }.associateBy { it.date }
    val current = currentWeekStart(today)
    return (WEEKS_DRAWN - 1 downTo 0).map { ago ->
        val start = current.minus(ago, DateTimeUnit.WEEK)
        val dates = List(DAYS_IN_WEEK) { start.plus(it, DateTimeUnit.DAY) }
        WeekStrain(start, dates.map { date -> byDate[date]?.activities?.mapNotNull { it.strain.value }?.maxOrNull() }, dates.count { it <= today })
    }
}

package app.circlet.core

import kotlin.math.roundToInt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Where a day falls in the cycle. Everything but [PERIOD] is an estimate from the calendar, not a measurement. */
enum class CyclePhase {
    PERIOD,
    FOLLICULAR,
    OVULATORY,
    LUTEAL,
}

/** Logged days further apart than this belong to different periods. */
private const val SAME_PERIOD_GAP = 3

/** Cycles outside this length are left out of the average: a missed log, more often than a real cycle. */
private val USABLE_LENGTH = 18..50
private const val RECENT_CYCLES = 6

/** The luteal phase varies least between people, so ovulation is counted back from the next period. */
private const val LUTEAL_DAYS = 14
private const val OVULATORY_SPREAD = 2

/**
 * The cycle as of [today], from the period days the user logged.
 * [length] is the average of recent cycles, null until two periods are logged. [day] counts from 1 on the first day of the period.
 */
data class CycleView(
    val starts: List<LocalDate>,
    val length: Int?,
    val day: Int?,
    val phase: CyclePhase?,
    val nextPeriod: LocalDate?,
)

fun cycleView(periodDays: Set<LocalDate>, today: LocalDate): CycleView {
    val starts = periodStarts(periodDays.filter { it <= today })
    val length = averageCycle(starts)
    val last = starts.lastOrNull()
    val next = if (last != null && length != null) last.plus(length, DateTimeUnit.DAY) else null
    // Long after the last log the count says nothing, so it is not shown.
    val day = last?.let { it.daysUntil(today) + 1 }?.takeIf { it <= USABLE_LENGTH.last }
    return CycleView(starts, length, day, if (day == null) null else phaseOn(today, periodDays, starts, length), next)
}

/** The first day of each logged period, oldest first. */
fun periodStarts(periodDays: Collection<LocalDate>): List<LocalDate> {
    val ordered = periodDays.sorted()
    return ordered.filterIndexed { i, day -> i == 0 || ordered[i - 1].daysUntil(day) > SAME_PERIOD_GAP }
}

private fun averageCycle(starts: List<LocalDate>): Int? = starts.zipWithNext { a, b -> a.daysUntil(b) }
    .filter { it in USABLE_LENGTH }.takeLast(RECENT_CYCLES)
    .takeIf { it.isNotEmpty() }?.average()?.roundToInt()

/** The phase of [date], or null when the logs around it cannot place it. */
fun phaseOn(date: LocalDate, periodDays: Set<LocalDate>, starts: List<LocalDate>, length: Int?): CyclePhase? {
    if (date in periodDays) return CyclePhase.PERIOD
    val start = starts.lastOrNull { it <= date } ?: return null
    val next = starts.firstOrNull { it > date } ?: length?.let { start.plus(it, DateTimeUnit.DAY) } ?: return null
    if (start.daysUntil(next) !in USABLE_LENGTH || date >= next) return null
    val ovulation = next.minus(LUTEAL_DAYS, DateTimeUnit.DAY)
    val away = ovulation.daysUntil(date)
    return when {
        away < -OVULATORY_SPREAD -> CyclePhase.FOLLICULAR
        away <= OVULATORY_SPREAD -> CyclePhase.OVULATORY
        else -> CyclePhase.LUTEAL
    }
}

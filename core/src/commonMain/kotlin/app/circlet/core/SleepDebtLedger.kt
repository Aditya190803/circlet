package app.circlet.core

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.LocalDate

const val SLEEP_DEBT_WINDOW_DAYS = 7

fun estimatedSleepBaseline(age: Int? = null): Metric<Duration> =
    Metric.of((if (age != null && age < 18) 9 else 8).hours, Confidence.LOW)

/** Positive adds debt. Negative is surplus sleep available to repay earlier debt. */
fun DaySummary.sleepDebtChange(): Metric<Duration> =
    sleepDebtChange(sleep, naps, sleepNeed.breakdown?.baseline ?: estimatedSleepBaseline())

fun sleepDebtChange(
    sleep: Metric<SleepSession>,
    naps: List<SleepSession>,
    baseline: Metric<Duration>,
): Metric<Duration> {
    val night = sleep.value ?: return Metric.absent(sleep.absentReason ?: AbsentReason.NO_SLEEP)
    val need = baseline.value ?: return Metric.absent(baseline.absentReason ?: AbsentReason.NOT_ENOUGH_DATA)
    val asleep = naps.fold(night.timeAsleep) { total, nap -> total + nap.timeAsleep }
    return Metric.of(need - asleep, maxOf(sleep.confidence, baseline.confidence))
}

/**
 * Sleep still owed on the last night from [from] to [to]. A scored night carries its own figure;
 * without one (an imported night) the balance is rebuilt from the nights in the range.
 */
fun sleepDebtForRange(days: List<DaySummary>, from: LocalDate, to: LocalDate): SleepDebt {
    val inRange = days.filter { it.date in from..to }.distinctBy { it.date }.sortedBy { it.date }
    val nights = inRange.filter { it.sleep.present }
    val last = inRange.lastOrNull { it.sleepNeed.breakdown != null || it.sleep.present }
    val owed = last?.sleepNeed?.breakdown?.debt
    if (nights.isEmpty() || owed == null) return sleepDebtBalance(inRange.map { it.sleepDebtChange() })
    return SleepDebt(Metric.of(owed, nights.maxOf { it.sleepDebtChange().confidence }), nights.size)
}

/** The balance after [changes], oldest first. A night with no reading only lets the debt fade. */
fun sleepDebtBalance(changes: List<Metric<Duration>>): SleepDebt {
    val tracked = changes.filter { it.present }
    if (tracked.isEmpty()) return SleepDebt(Metric.absent(AbsentReason.NOT_ENOUGH_DATA))
    val balance = changes.fold(Duration.ZERO) { owed, change -> nextSleepDebt(owed, change.value ?: Duration.ZERO) }
    return SleepDebt(Metric.of(balance, tracked.maxOf { it.confidence }), tracked.size)
}

// The debt law, fitted to WHOOP's nightly "Sleep debt" (77 nights): about 3 minutes off.

/** Share of yesterday's debt still owed today. */
private const val DEBT_CARRY = 0.65

/** Share of a night's shortfall added to the debt. */
private const val DEBT_SHORTFALL_SHARE = 0.5

/** WHOOP never reported more debt than this. */
val SLEEP_DEBT_CAP: Duration = 127.minutes

private fun nextSleepDebt(owed: Duration, shortfall: Duration): Duration =
    (owed * DEBT_CARRY + shortfall * DEBT_SHORTFALL_SHARE).coerceIn(Duration.ZERO, SLEEP_DEBT_CAP).inWholeSeconds.seconds

/**
 * Debt carried into tonight's need. [previousDebt] is the debt inside last night's need,
 * [previousNeedWithoutDebt] that need without it, and [asleep] the sleep that night got.
 * With no night recorded the old debt still decays.
 */
fun carriedSleepDebt(previousDebt: Duration, previousNeedWithoutDebt: Duration, asleep: Duration?): Duration =
    nextSleepDebt(previousDebt, if (asleep == null) Duration.ZERO else previousNeedWithoutDebt - asleep)

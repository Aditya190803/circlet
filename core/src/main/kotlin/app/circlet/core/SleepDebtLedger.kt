package app.circlet.core

import java.time.Duration
import java.time.LocalDate

const val SLEEP_DEBT_WINDOW_DAYS = 7

fun estimatedSleepBaseline(age: Int? = null): Metric<Duration> =
    Metric.of(Duration.ofHours(if (age != null && age < 18) 9 else 8), Confidence.LOW)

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
    val asleep = naps.fold(night.timeAsleep) { total, nap -> total.plus(nap.timeAsleep) }
    return Metric.of(need.minus(asleep), maxOf(sleep.confidence, baseline.confidence))
}

fun sleepDebtForRange(days: List<DaySummary>, from: LocalDate, to: LocalDate): SleepDebt =
    sleepDebtBalance(
        days.filter { it.date in from..to }.distinctBy { it.date }.sortedBy { it.date }.map { it.sleepDebtChange() },
    )

/** Missing nights do not change the balance. Surplus only repays debt already incurred. */
fun sleepDebtBalance(changes: List<Metric<Duration>>): SleepDebt {
    val tracked = changes.filter { it.present }
    if (tracked.isEmpty()) return SleepDebt(Metric.absent(AbsentReason.NOT_ENOUGH_DATA))
    val balance = tracked.fold(Duration.ZERO) { total, change ->
        maxOf(Duration.ZERO, total.plus(requireNotNull(change.value)))
    }
    return SleepDebt(Metric.of(balance, tracked.maxOf { it.confidence }), tracked.size)
}

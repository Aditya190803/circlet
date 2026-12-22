// Sleep consistency and sleep performance, fitted to a WHOOP data export
// (physiological_cycles.csv and sleeps.csv, 77 nights, July–October 2026).
// Performance reproduces WHOOP's "Sleep performance %" to about 4.5 points.

package app.circlet.analytics.sleep

import kotlin.math.abs

/** Nights before this one its sleep and wake times are compared with. */
internal const val CONSISTENCY_NIGHTS = 3

/** Nights further back than this are not recent enough to compare with. */
internal const val CONSISTENCY_LOOKBACK_DAYS = 7

/** When a night began and ended, in minutes after local midnight. */
internal data class SleepClockTimes(val asleepAt: Int, val awakeAt: Int)

/**
 * Sleep consistency: how far this night's sleep and wake times sit, on average, from the
 * nights in [before]. Fitted to WHOOP's "Sleep consistency %" (correlation 0.91, about 6 points off).
 */
internal fun sleepConsistency(night: SleepClockTimes, before: List<SleepClockTimes>): Double? {
    if (before.isEmpty()) return null
    val minutesApart = before.map { clockGap(night.asleepAt, it.asleepAt) + clockGap(night.awakeAt, it.awakeAt) }.average()
    return (91.2 - 0.138 * minutesApart).coerceIn(0.0, 100.0)
}

/** The shorter way round the clock, so 23:50 and 00:10 are 20 minutes apart. */
private fun clockGap(a: Int, b: Int): Int = abs(a - b).let { minOf(it, MINUTES_PER_DAY - it) }

private const val MINUTES_PER_DAY = 24 * 60

/**
 * Sleep performance from hours against need, efficiency and consistency, each in percent.
 * Without efficiency or consistency it falls back to hours against need alone, using the
 * fit of that column by itself.
 */
internal fun blendedSleepPerformance(hoursPct: Double, efficiencyPct: Double?, consistencyPct: Double?): Double {
    val hours = hoursPct.coerceIn(0.0, 100.0)
    val score = if (efficiencyPct != null && consistencyPct != null) {
        -74.2 + 0.883 * hours + 0.658 * efficiencyPct + 0.432 * consistencyPct
    } else {
        10.5 + 0.917 * hours
    }
    return score.coerceIn(0.0, 100.0)
}

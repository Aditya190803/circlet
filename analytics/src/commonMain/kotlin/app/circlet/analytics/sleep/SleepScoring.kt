// Sleep consistency and sleep performance, fitted to a WHOOP data export
// (physiological_cycles.csv and sleeps.csv, 77 nights, July–October 2026).
// Performance reproduces WHOOP's "Sleep performance %" to about 4.5 points.

package app.circlet.analytics.sleep

import kotlin.math.abs
import kotlin.math.exp

/** Nights before this one its sleep and wake times are compared with. */
internal const val CONSISTENCY_NIGHTS = 4

/** Nights further back than this are not recent enough to compare with. */
internal const val CONSISTENCY_LOOKBACK_DAYS = 7

/** Recency weights (lag 1..4, newest first) fitted to 73 nights in a WHOOP export (~2.6 points MAE). */
private val CONSISTENCY_WEIGHTS = doubleArrayOf(0.3800, 0.2755, 0.1997, 0.1448)

private const val CONSISTENCY_SCALE = 102.67
private const val CONSISTENCY_DECAY = 0.002520

/** When a night began and ended, in minutes after local midnight. */
internal data class SleepClockTimes(val asleepAt: Int, val awakeAt: Int)

/**
 * Sleep consistency: recency-weighted clock distance from the prior nights in [before]
 * (oldest first), mapped through exponential decay. Fitted to WHOOP's "Sleep consistency %"
 * across 73 nights (correlation 0.95, about 2.6 points MAE). With fewer than
 * [CONSISTENCY_NIGHTS] nights, the leading recency weights are re-normalised over them.
 */
internal fun sleepConsistency(night: SleepClockTimes, before: List<SleepClockTimes>): Double? {
    if (before.isEmpty()) return null
    val recent = before.takeLast(CONSISTENCY_NIGHTS)
    var weightedGap = 0.0
    var weightSum = 0.0
    for (lag in recent.indices) {
        val prior = recent[recent.lastIndex - lag]
        val w = CONSISTENCY_WEIGHTS[lag]
        val gap = clockGap(night.asleepAt, prior.asleepAt) + clockGap(night.awakeAt, prior.awakeAt)
        weightedGap += w * gap
        weightSum += w
    }
    val meanGap = weightedGap / weightSum
    return (CONSISTENCY_SCALE * exp(-CONSISTENCY_DECAY * meanGap)).coerceIn(0.0, 100.0)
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

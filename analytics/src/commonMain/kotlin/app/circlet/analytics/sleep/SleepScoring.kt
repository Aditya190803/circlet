// Sleep debt carry-over and sleep performance, fitted to a WHOOP data export
// (physiological_cycles.csv and sleeps.csv, 77 nights, July–October 2026).
// Debt reproduces WHOOP's nightly "Sleep debt" to about 3 minutes; performance
// reproduces WHOOP's "Sleep performance %" to about 4.5 points.

package app.circlet.analytics.sleep

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Share of yesterday's debt still owed today. */
internal const val DEBT_CARRY = 0.65

/** Share of last night's shortfall added to the debt. */
internal const val DEBT_SHORTFALL_SHARE = 0.5

/** WHOOP never reported more debt than this. */
internal val DEBT_CAP: Duration = 127.minutes

/**
 * Debt carried into tonight's need. [previousDebt] is the debt inside last night's need,
 * [previousNeedWithoutDebt] that need without it, and [asleep] the sleep that night got.
 * With no night recorded the old debt still decays.
 */
internal fun carriedSleepDebt(previousDebt: Duration, previousNeedWithoutDebt: Duration, asleep: Duration?): Duration {
    val shortfall = asleep?.let { (previousNeedWithoutDebt - it).inWholeSeconds.toDouble() } ?: 0.0
    val seconds = DEBT_CARRY * previousDebt.inWholeSeconds + DEBT_SHORTFALL_SHARE * shortfall
    return seconds.coerceIn(0.0, DEBT_CAP.inWholeSeconds.toDouble()).toLong().seconds
}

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

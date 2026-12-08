package app.circlet.analytics.stress

import app.circlet.analytics.strain.resolveMaxHr
import app.circlet.core.DaySummary
import app.circlet.core.Profile
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

// Stress as WHOOP describes its Stress Monitor: each reading's heart rate and HRV set against
// the person's 14-day HRV baseline and usual resting heart rate, with exercise held out so a
// workout does not read as stress. WHOOP publishes the inputs but not the weights, so the
// weights here put a relaxed seated reading in the low band and a clearly aroused one in the high.

private const val BASELINE_DAYS = 14
private const val MIN_BASELINE_NIGHTS = 4
private const val WINDOW_MS = 300_000L
private const val MIN_WINDOW_BEATS = 120
private const val MIN_WINDOW_DIFFS = 100

/** The night-time anchors a day's readings are compared with, and the heart rate that counts as exercise. */
internal data class StressBaseline(val lnRmssd: Double, val restingBpm: Double, val maxBpm: Double, val exerciseFloorBpm: Double)

/** One five-minute reading: when it ends, mean heart rate, and RMSSD over clean successive beats. */
internal data class StressReading(val endMs: Long, val meanBpm: Double, val rmssdMs: Double)

/** The last [BASELINE_DAYS] nights before [date], or null with fewer than [MIN_BASELINE_NIGHTS] of both HRV and resting heart rate. */
internal fun stressBaseline(history: List<DaySummary>, date: LocalDate, profile: Profile): StressBaseline? {
    val recent = history.filter { it.date < date && it.date >= date.minus(BASELINE_DAYS, DateTimeUnit.DAY) }
    val hrv = recent.mapNotNull { it.heart.hrv.rmssdMs.value?.takeIf { v -> v > 0 } }
    val resting = recent.mapNotNull { it.heart.resting.bpm.value?.toDouble() }
    if (hrv.size < MIN_BASELINE_NIGHTS || resting.size < MIN_BASELINE_NIGHTS) return null
    val rhr = resting.average()
    val maxHr = resolveMaxHr(profile, date)?.takeIf { it > rhr + 20 } ?: (rhr + 120)
    // The same floor auto-detection uses for a workout.
    val floor = max(rhr + 40, rhr + 0.45 * (maxHr - rhr))
    return StressBaseline(hrv.map { ln(it) }.average(), rhr, maxHr, floor)
}

/**
 * Readings over wall-clock five-minute windows of beat intervals [nnMs] ending at [timesMs].
 * A window needs [MIN_WINDOW_BEATS] beats and [MIN_WINDOW_DIFFS] successive differences within 20%.
 */
internal fun stressReadings(nnMs: List<Double>, timesMs: List<Double>): List<StressReading> {
    val out = ArrayList<StressReading>()
    var i = 0
    while (i < nnMs.size) {
        val bin = timesMs[i].toLong() / WINDOW_MS
        var j = i
        while (j < nnMs.size && timesMs[j].toLong() / WINDOW_MS == bin) j++
        if (j - i >= MIN_WINDOW_BEATS) {
            var squares = 0.0
            var diffs = 0
            for (k in i + 1 until j) {
                val d = nnMs[k] - nnMs[k - 1]
                if (abs(d) <= 0.2 * nnMs[k - 1]) {
                    squares += d * d
                    diffs++
                }
            }
            if (diffs >= MIN_WINDOW_DIFFS) {
                val mean = nnMs.subList(i, j).average()
                out += StressReading((bin + 1) * WINDOW_MS, 60_000.0 / mean, sqrt(squares / diffs))
            }
        }
        i = j
    }
    return out
}

/** True when the reading's heart rate is at the workout floor, which WHOOP keeps out of stress. */
internal fun StressBaseline.isExercise(reading: StressReading): Boolean = reading.meanBpm >= exerciseFloorBpm

/**
 * 0–100, where 100 is 3 on WHOOP's 0–3 scale.
 * Heart rate counts as its share of the reserve above resting; HRV as how far its log sits below the nightly baseline.
 * A relaxed seated reading (a tenth of reserve, HRV 25% under the night) scores about 0.8.
 */
internal fun personalStressScore(reading: StressReading, base: StressBaseline): Double {
    val reserve = ((reading.meanBpm - base.restingBpm) / (base.maxBpm - base.restingBpm)).coerceIn(0.0, 1.0)
    val hrvDrop = (base.lnRmssd - ln(reading.rmssdMs.coerceAtLeast(1.0))).coerceAtLeast(0.0)
    val scale = 0.3 + 2.0 * reserve + 1.0 * hrvDrop
    return (scale / 3.0 * 100.0).coerceIn(0.0, 100.0)
}

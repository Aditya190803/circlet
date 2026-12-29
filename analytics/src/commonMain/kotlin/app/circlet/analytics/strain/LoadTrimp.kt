package app.circlet.analytics.strain

import app.circlet.analytics.support.Scored
import app.circlet.analytics.support.finite
import app.circlet.analytics.support.mean
import app.circlet.analytics.support.needBaselineNote
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

// Cardiovascular strain from per-minute heart-rate reserve (HRR), mapped to 0–21:
// zero load below STRAIN_HRR_CUTOFF, exponential weight above it, and a smooth
// zero-start ramp-plus-log map. Fitted to 264 workouts in a WHOOP data export
// and recalibrated for per-minute mean HR on 21 active stretches (about 0.21
// strain points MAE on workouts; verified consistent with 97% of full-day cycles).
//
// CTL/ATL/TSB ported from OpenStrap lib/src/onehz/clinical/load_trimp.dart
// (Banister 1991 impulse-response model).

internal const val STRAIN_HRR_CUTOFF = 0.3903

internal const val STRAIN_EXP_STEEPNESS = 6.9069

internal const val STRAIN_HRR_CAP = 1.15

internal const val STRAIN_RAMP_HEIGHT = 3.9490

internal const val STRAIN_RAMP_HALF_LOAD = 0.25

internal const val STRAIN_LOG_SCALE = 7.0507

internal const val STRAIN_LOAD_SCALE = 0.012784

internal const val CTL_ATL_MIN_DAYS = 14

internal data class LoadState(val ctl: Double, val atl: Double, val tsb: Double)

private fun anchorsValid(restingHr: Double?, maxHr: Double?): Boolean =
    finite(restingHr) && finite(maxHr) && maxHr!! > restingHr!!

/** One minute's active cardiovascular load from per-minute mean [hr]. Zero below [STRAIN_HRR_CUTOFF]. */
internal fun minuteStrainLoad(hr: Double, restingHr: Double, maxHr: Double): Double {
    if (!hr.isFinite() || hr <= 0.0) return 0.0
    val x = ((hr - restingHr) / (maxHr - restingHr)).coerceIn(0.0, STRAIN_HRR_CAP)
    return if (x >= STRAIN_HRR_CUTOFF) exp(STRAIN_EXP_STEEPNESS * (x - 0.5)) else 0.0
}

/** Monotonic 0–21 strain from accumulated active [load]; exactly 0 at zero load. */
internal fun strainFromLoad(load: Double): Double {
    if (!load.isFinite() || load <= 0.0) return 0.0
    val ramp = STRAIN_RAMP_HEIGHT * load / (load + STRAIN_RAMP_HALF_LOAD)
    val logPart = STRAIN_LOG_SCALE * ln(1.0 + STRAIN_LOAD_SCALE * load)
    return (ramp + logPart).coerceIn(0.0, 21.0)
}

internal fun strainScoreFromSeries(
    hrPerMin: List<Double>,
    restingHr: Double?,
    maxHr: Double?,
): Scored<Double> {
    if (!anchorsValid(restingHr, maxHr)) {
        return Scored.absent("strain needs finite RHR < HRmax")
    }
    var load = 0.0
    var wornMinutes = 0
    for (hr in hrPerMin) {
        if (!hr.isFinite() || hr <= 0.0) continue
        load += minuteStrainLoad(hr, restingHr!!, maxHr!!)
        wornMinutes++
    }
    if (wornMinutes == 0) {
        return Scored.absent("strain needs at least one worn minute")
    }
    return Scored.of(
        strainFromLoad(load),
        0.6,
        "exponential HRR load above threshold, zero-start log-mapped to 0–21",
    )
}

internal fun strainCurveFromSeries(
    hrPerMin: List<Double>,
    restingHr: Double?,
    maxHr: Double?,
): List<Double>? {
    if (!anchorsValid(restingHr, maxHr)) return null
    var load = 0.0
    var wornMinutes = 0
    val out = DoubleArray(hrPerMin.size)
    var last = 0.0
    for (i in hrPerMin.indices) {
        val hr = hrPerMin[i]
        if (hr.isFinite() && hr > 0.0) {
            load += minuteStrainLoad(hr, restingHr!!, maxHr!!)
            wornMinutes++
            last = strainFromLoad(load)
        }
        out[i] = last
    }
    return if (wornMinutes == 0) null else out.toList()
}

internal fun ctlAtlTsb(
    dailyTrimp: List<Double>,
    ctlDays: Double = 42.0,
    atlDays: Double = 7.0,
    minDays: Int = CTL_ATL_MIN_DAYS,
    primeDays: Int = 7,
): Scored<LoadState> {
    if (dailyTrimp.size < minDays) {
        return Scored.absent(needBaselineNote(dailyTrimp.size, minDays))
    }
    val lc = 1 - exp(-1 / ctlDays)
    val la = 1 - exp(-1 / atlDays)
    val prime = min(max(primeDays, 1), dailyTrimp.size)
    val seed = mean(dailyTrimp.subList(0, prime))!!
    var ctl = seed
    var atl = seed
    for (i in prime until dailyTrimp.size) {
        ctl += lc * (dailyTrimp[i] - ctl)
        atl += la * (dailyTrimp[i] - atl)
    }
    val conf = (dailyTrimp.size / 42.0).coerceIn(0.3, 0.85)
    return Scored.of(
        LoadState(ctl, atl, ctl - atl),
        conf,
        "Banister CTL(42d)/ATL(7d)/TSB, primed from the first $prime observed days",
    )
}

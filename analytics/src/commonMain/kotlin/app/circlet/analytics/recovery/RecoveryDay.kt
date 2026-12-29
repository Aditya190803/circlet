// Day-level recovery entry. Composes OpenStrap wellness/readiness_composite.dart
// (personal-baseline robust z) with the ln(RMSSD) baseline from clinical/readiness_lnrmssd.dart.
// Weights and the logistic score curve are fitted to 63 calibrated nights in a WHOOP data export:
// recovery follows HRV and sleep performance, with small contributions from resting heart rate
// and breathing rate. The fit reproduces WHOOP's score to about 4.6 points MAE (r = 0.965).
// Time is not read here.

package app.circlet.analytics.recovery

import app.circlet.analytics.foundations.roundHalfAwayFromZero
import app.circlet.analytics.sleep.coreValue
import app.circlet.analytics.sleep.reasonFromNote
import app.circlet.core.AbsentReason
import app.circlet.core.CalibrationStatus
import app.circlet.core.Confidence
import app.circlet.core.DayHeart
import app.circlet.core.DaySummary
import app.circlet.core.Metric
import app.circlet.core.Recovery
import app.circlet.core.RecoveryDriver
import app.circlet.core.RecoveryDriverKind
import app.circlet.core.SleepPerformance
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/**
 * One recovery score for the day that produced [heart] and [sleepPerformance].
 *
 * [history] is older than that day, oldest first. A driver lists score points,
 * positive when the input raised readiness. The score is personal, and calibration
 * ready, once its inputs have fourteen nights of baseline.
 */
fun computeRecovery(
    heart: DayHeart,
    sleepPerformance: SleepPerformance,
    history: List<DaySummary>,
): Recovery {
    val nights = history.map(::nightInputs)
    val tonight = NightInputs(
        hrv = heart.hrv.rmssdMs.value?.let { if (it > 0.0) ln(it) else null },
        rhr = heart.resting.bpm.value?.toDouble(),
        resp = heart.respiratoryRate.breathsPerMinute.value,
        sleep = sleepPerformance.percent.value?.toDouble(),
    )
    val baseline = Baselines.before(nights, nights.size)
    val metric = readinessComposite(baseline.inputsFor(tonight), pooledLabels = emptySet())
    val compositeZ = metric.value?.compositeZ
    val calibration = if (compositeZ != null) CalibrationStatus.READY else CalibrationStatus.CALIBRATING
    // Before the baseline is ready, a few of this user's own nights still say more than population norms.
    val earlyZ = if (compositeZ != null) null else {
        readinessComposite(baseline.inputsFor(tonight), minBaseline = recoveryEarlyNights, pooledLabels = emptySet()).value?.compositeZ
    }
    val score = when {
        compositeZ != null -> coreValue(recoveryPoints(compositeZ), metric.confidence)
        earlyZ != null -> {
            // The spread of a handful of nights is a guess, so the score moves less until there are more.
            val trust = maxOf(baseline.hrv.size, baseline.sleep.size).toDouble() / readinessCompositeMinBaseline
            Metric.of(recoveryPoints(earlyZ.coerceIn(-2.0, 2.0) * trust.coerceAtMost(1.0)), Confidence.LOW)
        }
        else -> Metric.absent(reasonFromNote(metric.note))
    }
    val points = scorePoints(compositeZ, metric.drivers)
    val drivers = listOf(
        driver(
            RecoveryDriverKind.HRV,
            points["HRV"],
            tonight.hrv,
            baseline.hrv.size,
            heart.hrv.rmssdMs.absentReason,
            metric.note,
            "HRV",
        ),
        driver(
            RecoveryDriverKind.RESTING_HEART_RATE,
            points["RHR"],
            tonight.rhr,
            baseline.rhr.size,
            heart.resting.bpm.absentReason,
            metric.note,
            "RHR",
        ),
        driver(
            RecoveryDriverKind.SLEEP,
            points["sleep"],
            tonight.sleep,
            baseline.sleep.size,
            sleepPerformance.percent.absentReason ?: AbsentReason.NO_SLEEP,
            metric.note,
            "sleep",
        ),
        driver(
            RecoveryDriverKind.RESPIRATORY_RATE,
            points["RR"],
            tonight.resp,
            baseline.resp.size,
            heart.respiratoryRate.breathsPerMinute.absentReason,
            metric.note,
            "RR",
        ),
    )
    return Recovery(score, calibration, drivers)
}

/** Nights of each input a baseline keeps, newest first. Bounds the work when old history is loaded. */
internal const val recoveryBaselineNights = 60

private const val recoveryLogisticIntercept = 0.3641
private const val recoveryLogisticSlope = 1.1107

/** Score of a night that sits exactly on this user's baseline. */
internal val recoveryTypicalScore: Double = recoveryScore(0.0)

/** Own nights needed before a low-confidence score is read against them. */
internal const val recoveryEarlyNights = 4

private fun recoveryPoints(z: Double): Int = roundHalfAwayFromZero(recoveryScore(z)).toInt()

/** Logistic in composite [z], smoothly saturating inside 1..99 as WHOOP's scores do. */
internal fun recoveryScore(z: Double): Double =
    (1.0 + 98.0 / (1.0 + exp(-(recoveryLogisticIntercept + recoveryLogisticSlope * z)))).coerceIn(1.0, 99.0)

private data class NightInputs(val hrv: Double?, val rhr: Double?, val resp: Double?, val sleep: Double?)

private fun nightInputs(day: DaySummary) = NightInputs(
    hrv = day.heart.hrv.rmssdMs.value?.let { if (it > 0.0) ln(it) else null },
    rhr = day.heart.resting.bpm.value?.toDouble(),
    resp = day.heart.respiratoryRate.breathsPerMinute.value,
    sleep = day.sleepPerformance.percent.value?.toDouble(),
)

/** The last [recoveryBaselineNights] values of each input before one night. */
private class Baselines(val hrv: List<Double>, val rhr: List<Double>, val resp: List<Double>, val sleep: List<Double>) {
    fun inputsFor(night: NightInputs): List<ReadinessInput> = listOf(
        hrvInput(night.hrv, hrv).copy(weight = 0.5783),
        rhrInput(night.rhr, rhr).copy(weight = 0.0439),
        respInput(night.resp, resp).copy(weight = 0.0095),
        ReadinessInput("sleep", night.sleep, sleep, goodSign = 1, weight = 0.3683),
    )

    companion object {
        fun before(nights: List<NightInputs>, end: Int): Baselines {
            fun take(pick: (NightInputs) -> Double?): List<Double> {
                val out = ArrayList<Double>()
                var i = end - 1
                while (i >= 0 && out.size < recoveryBaselineNights) {
                    pick(nights[i])?.let(out::add)
                    i--
                }
                out.reverse()
                return out
            }
            return Baselines(take { it.hrv }, take { it.rhr }, take { it.resp }, take { it.sleep })
        }
    }
}

/**
 * Attribute the curved score delta from baseline (`recoveryScore(z) - recoveryScore(0)`)
 * across drivers using the exact secant slope, so driver points preserve signs and sum
 * to the total move from baseline even in the logistic tails.
 */
private fun scorePoints(
    compositeZ: Double?,
    drivers: List<app.circlet.analytics.foundations.Driver>?,
): Map<String, Double> {
    if (compositeZ == null || drivers.isNullOrEmpty()) return emptyMap()
    val slope = if (abs(compositeZ) > 1e-6) {
        (recoveryScore(compositeZ) - recoveryTypicalScore) / compositeZ
    } else {
        val p0 = 1.0 / (1.0 + exp(-recoveryLogisticIntercept))
        98.0 * recoveryLogisticSlope * p0 * (1.0 - p0)
    }
    val points = LinkedHashMap<String, Double>()
    for (driver in drivers) {
        points[driver.label] = slope * driver.contribution
    }
    return points
}

private fun driver(
    kind: RecoveryDriverKind,
    contribution: Double?,
    value: Double?,
    baseline: Int,
    source: AbsentReason?,
    note: String?,
    label: String,
): RecoveryDriver {
    if (contribution != null) return RecoveryDriver(kind, contribution, null)
    val reason = when {
        value == null -> source ?: AbsentReason.NOT_ENOUGH_DATA
        baseline < readinessCompositeMinBaseline -> AbsentReason.CALIBRATING
        note?.contains("$label: baseline_dispersion_below_quantum") == true -> AbsentReason.SIGNAL_TOO_NOISY
        else -> AbsentReason.NOT_ENOUGH_DATA
    }
    return RecoveryDriver(kind, null, reason)
}

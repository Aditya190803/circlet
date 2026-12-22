package app.circlet.analytics.stress

import app.circlet.core.DaySummary
import app.circlet.core.Profile
import app.circlet.analytics.support.confidenceTier
import app.circlet.analytics.support.median
import app.circlet.core.AbsentReason
import app.circlet.core.DayStress
import app.circlet.core.Metric
import app.circlet.core.Sample
import app.circlet.core.SignalBounds
import app.circlet.core.StressBand
import app.circlet.core.StressBandMinutes
import app.circlet.core.StressPoint
import app.circlet.core.stressBandOf
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus

// With four or more nights of history, each five-minute reading is scored against the
// person's own baseline (PersonalStress.kt) and readings at workout heart rates are left out.
// Before that, the fallback is ported from OpenStrap lib/src/onehz/clinical/stress_si.dart (Baevsky &
// Berseneva 2008). Each surviving ~5-minute window is one timeline point.
// The day score is the saturating map of the median window, half-scale at
// Baevsky's normal/elevated boundary of 150. Windows whose RR range is under
// 20 ms are quantization and are dropped, so a flat series stays absent.

private const val NORMAL_UPPER_SI = 150.0

fun dayStress(
    samples: List<Sample>,
    zone: TimeZone,
    date: LocalDate,
    now: Instant,
    history: List<DaySummary> = emptyList(),
    profile: Profile? = null,
): DayStress {
    val nowSec = now.epochSeconds
    val range = dayRange(date, zone)
    val clipped = ArrayList<Sample>()
    for (sample in samples) {
        if (sample.epochSecond <= nowSec && sample.epochSecond in range) clipped.add(sample)
    }
    val beats = beatsOf(clipped)
    if (beats == null) {
        return DayStress(Metric.absent(AbsentReason.NOT_ENOUGH_DATA), emptyList())
    }
    val (nn, times) = beats
    val baseline = profile?.let { stressBaseline(history, date, it) }
    if (baseline != null) return personalDay(nn, times, baseline, motionByWindow(clipped.sortedBy { it.epochSecond }))
    val windows = stressWindows(nn, times) ?: return DayStress(
        Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
        emptyList(),
    )
    if (windows.isEmpty()) {
        return DayStress(Metric.absent(AbsentReason.SIGNAL_TOO_NOISY), emptyList())
    }
    val timeline = windows.map { StressPoint(Instant.fromEpochMilliseconds(it.endTimeMs.toLong()), siToScore(it.si)) }
    val score = siToScore(median(windows.map { it.si })!!)
    val conf = (0.4 + windows.size / 60.0).coerceIn(0.4, 0.7)
    return DayStress(Metric.of(score, confidenceTier(conf)), timeline, stressBandMinutes(timeline))
}

private fun personalDay(nn: List<Double>, times: List<Double>, baseline: StressBaseline, motion: Map<Long, Double>): DayStress {
    val readings = stressReadings(nn, times, motion)
    if (readings.isEmpty()) return DayStress(Metric.absent(AbsentReason.SIGNAL_TOO_NOISY), emptyList())
    val resting = readings.filterNot(baseline::isExercise)
    if (resting.isEmpty()) return DayStress(Metric.absent(AbsentReason.NOT_ENOUGH_DATA), emptyList())
    val timeline = resting.map { StressPoint(Instant.fromEpochMilliseconds(it.endMs), personalStressScore(it, baseline)) }
    val score = median(timeline.map { it.score })!!
    val conf = (0.5 + timeline.size / 60.0).coerceIn(0.5, 0.8)
    return DayStress(Metric.of(score, confidenceTier(conf)), timeline, stressBandMinutes(timeline))
}

/**
 * Whole minutes per stress band from a timeline. Each point counts until the
 * next, capped at [maxGap] so a long pause (the strap off the wrist) does not
 * count as time in a band. The cut-offs are the core [stressBandOf] bands, so
 * this matches what the stress screen derived as a stand-in.
 */
internal fun stressBandMinutes(
    timeline: List<StressPoint>,
    maxGap: Duration = 10.minutes,
): StressBandMinutes {
    val seconds = LongArray(StressBand.entries.size)
    for (i in 0 until timeline.size - 1) {
        val current = timeline[i]
        val gap = timeline[i + 1].at - current.at
        if (gap > Duration.ZERO) {
            val counted = if (gap > maxGap) maxGap else gap
            seconds[stressBandOf(current.score).ordinal] += counted.inWholeSeconds
        }
    }
    fun minutes(band: StressBand): Int = (seconds[band.ordinal] / 60).toInt()
    return StressBandMinutes(
        lowMinutes = minutes(StressBand.LOW),
        mediumMinutes = minutes(StressBand.MEDIUM),
        highMinutes = minutes(StressBand.HIGH),
    )
}

/** Display map. SI 150 (top of Baevsky's normal band) lands at 50. */
internal fun siToScore(si: Double): Double {
    if (!si.isFinite() || si <= 0) return 0.0
    return (100.0 * si / (si + NORMAL_UPPER_SI)).coerceIn(0.0, 100.0)
}

private fun beatsOf(samples: List<Sample>): Pair<List<Double>, List<Double>>? {
    val sorted = if (samples.isEpochOrdered()) samples else samples.sortedBy { it.epochSecond }
    if (sorted.isEmpty()) return null
    val nn = ArrayList<Double>()
    val times = ArrayList<Double>()
    var cursor = sorted.first().epochSecond * 1000.0
    for (sample in sorted) {
        val start = sample.epochSecond * 1000.0
        if (start > cursor) cursor = start
        for (rr in sample.rrIntervalsMs) {
            if (!SignalBounds.plausibleRr(rr)) continue
            cursor += rr
            nn.add(rr.toDouble())
            times.add(cursor)
        }
    }
    return if (nn.isEmpty()) null else nn to times
}

/** True when no record precedes an earlier one; such an input sorts to itself. */
private fun List<Sample>.isEpochOrdered(): Boolean {
    for (i in 1 until size) {
        if (this[i].epochSecond < this[i - 1].epochSecond) return false
    }
    return true
}

/**
 * Epoch seconds of one local day. Exactly the instants whose local date is
 * [date], daylight-saving transitions included, so filtering by range is the
 * same as comparing local dates one sample at a time.
 */
private fun dayRange(date: LocalDate, zone: TimeZone): LongRange {
    val start = date.atStartOfDayIn(zone).epochSeconds
    val end = date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone).epochSeconds
    return start until end
}

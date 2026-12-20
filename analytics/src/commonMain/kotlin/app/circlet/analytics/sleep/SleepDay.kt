// Day-level sleep entry. Composes the OpenStrap segmentation, nap, cycle, debt,
// need, performance, and Phillips SRI ports into the core sleep types.
// Time zone and "now" are arguments. This file does not read a clock.

package app.circlet.analytics.sleep

import app.circlet.analytics.foundations.roundHalfAwayFromZero
import app.circlet.core.ADDED_NAP_ID_PREFIX
import app.circlet.core.ENTERED_SLEEP_ID_PREFIX
import app.circlet.core.isEntered
import app.circlet.core.AbsentReason
import app.circlet.core.Confidence
import app.circlet.core.DaySummary
import app.circlet.core.SLEEP_DEBT_WINDOW_DAYS
import app.circlet.core.ageOn
import app.circlet.core.estimatedSleepBaseline
import app.circlet.core.sleepDebtBalance
import app.circlet.core.sleepDebtChange
import app.circlet.core.Metric
import app.circlet.core.Profile
import app.circlet.core.Sample
import app.circlet.core.SleepConsistency
import app.circlet.core.SleepDebt
import app.circlet.core.SleepEdit
import app.circlet.core.SleepEpoch
import app.circlet.core.SleepKind
import app.circlet.core.SleepNeed
import app.circlet.core.SleepNeedBreakdown
import app.circlet.core.SleepPerformance
import app.circlet.core.SleepSession as CoreSession
import app.circlet.core.SleepStage
import app.circlet.core.WakeEvent
import app.circlet.core.SleepCycle as CoreCycle
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * Sleep for one local day: the main session, naps, and the need / debt /
 * performance / consistency figures that sit beside it on [app.circlet.core.DaySummary].
 */
data class SleepDay(
    val main: Metric<CoreSession>,
    val naps: List<CoreSession>,
    val need: SleepNeed,
    val debt: SleepDebt,
    val performance: SleepPerformance,
    val consistency: SleepConsistency,
)

/**
 * Sleep maths for [date].
 *
 * [samples] run from 18:00 local on the previous day through the end of [date].
 * [history] is older than [date], oldest first. [dayStrain] is today's strain on
 * the 0–21 scale; null means strain was not supplied and the need uses 0.
 * [profile] is accepted so a day engine can pass one [app.circlet.core.DayInput];
 * these sleep methods do not read age or sex.
 * [now] drops any sample after that instant.
 */
fun computeSleep(
    samples: List<Sample>,
    zone: TimeZone,
    date: LocalDate,
    now: Instant,
    profile: Profile,
    history: List<DaySummary>,
    dayStrain: Double? = null,
): SleepDay {
    val segments = segmentDay(alignSamples(samples, now), zone, date, profile, history)
    return finishSleep(segments, history, zone, date, profile, dayStrain)
}

/**
 * Stage sleep before the day engine calculates strain for the evening target. Only the strain-fed need changes between the two calls.
 */
internal data class SleepSegments(
    val series: AlignedSeries,
    val main: Metric<CoreSession>,
    val naps: List<CoreSession>,
)

internal fun segmentDay(
    series: AlignedSeries,
    zone: TimeZone,
    date: LocalDate,
    profile: Profile,
    history: List<DaySummary>,
    edit: SleepEdit? = null,
): SleepSegments {
    profile.hashCode()
    val added = addedNapSessions(date, edit)
    if (!series.worn || series.accel.isEmpty()) {
        val main = edit?.window?.let { enteredMain(date, it) } ?: Metric.absent(AbsentReason.NOT_WORN)
        return SleepSegments(series, main, added.outside(main.value))
    }
    val offsets = zoneOffsets(zone)
    val blocks = history.mapNotNull { day ->
        val session = day.sleep.value ?: return@mapNotNull null
        MidsleepBlock(
            startSec = session.start.epochSeconds.toInt(),
            endSec = session.end.epochSeconds.toInt(),
            dayKey = day.date.toString(),
        )
    }
    // One immobility mask for the night window and the naps. It covers the
    // same samples with the same settings both would compute, so sharing it
    // only skips the second scan.
    val mask = immobilityMask(series.accel)
    val segmentation = segmentSleep(
        accel = series.accel,
        hr1hz = series.hr,
        rrMs = series.rrMs,
        rrTsMs = series.rrTsMs,
        habitualMidsleepSec = habitualMidsleepSecFromHistory(blocks, tzOffsetResolver = offsets),
        tzOffsetResolver = offsets,
        vanHeesMask = mask,
        bandSleepState = series.bandState.takeIf { states -> states.any { it in 0..3 } },
        forcedWindow = edit?.window?.let { (start, end) ->
            ForcedWindow(start.epochSeconds.toInt(), end.epochSeconds.toInt())
        },
    )
    val main = when {
        edit?.deleted == true -> Metric.absent<CoreSession>(AbsentReason.NO_SLEEP)
        !segmentation.present || segmentation.tstSec == null ->
            edit?.window?.let { enteredMain(date, it) } ?: Metric.absent<CoreSession>(AbsentReason.NO_SLEEP)
        else -> coreValue(mainSession(date, segmentation, series), segmentation.confidence)
    }
    val rejected = edit?.rejectedNaps?.map { it.epochSeconds }.orEmpty().toSet()
    // A nap the user logged replaces any detected nap it overlaps.
    val logged = added.outside(main.value)
    val detected = napSessions(date, series, segmentation, mask).filter { nap ->
        nap.start.epochSeconds !in rejected && logged.none { it.start < nap.end && nap.start < it.end }
    }
    return SleepSegments(series, main, (detected + logged).sortedBy { it.start })
}

/**
 * The night the user entered, when the readings cannot stage it: the strap was off, or too little
 * of the window was observed. It has no stages, and its time asleep is the time the user gave.
 */
private fun enteredMain(date: LocalDate, window: Pair<Instant, Instant>): Metric<CoreSession> =
    Metric.of(enteredSession("$ENTERED_SLEEP_ID_PREFIX$date", SleepKind.MAIN, window.first, window.second), Confidence.LOW)

/** Drops naps that overlap [night]: that time is already counted as the night. */
private fun List<CoreSession>.outside(night: CoreSession?): List<CoreSession> =
    if (night == null) this else filterNot { it.start < night.end && night.start < it.end }

// Keyed by start, so a nap keeps its id when another is added or removed.
private fun addedNapSessions(date: LocalDate, edit: SleepEdit?): List<CoreSession> =
    edit?.addedNaps.orEmpty().sortedBy { it.start }.map { nap ->
        enteredSession("$ADDED_NAP_ID_PREFIX$date-${nap.start.epochSeconds}", SleepKind.NAP, nap.start, nap.end)
    }

private fun enteredSession(id: String, kind: SleepKind, start: Instant, end: Instant): CoreSession = CoreSession(
    id = id,
    kind = kind,
    start = start,
    end = end,
    epochs = emptyList(),
    cycles = emptyList(),
    latency = Duration.ZERO,
    efficiency = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
    wakeEvents = emptyList(),
    timeInBed = end - start,
    timeAsleep = end - start,
)

/** The cheap half of [computeSleep]: need, debt, performance and consistency. */
internal fun finishSleep(
    segments: SleepSegments,
    history: List<DaySummary>,
    zone: TimeZone,
    date: LocalDate,
    profile: Profile,
    dayStrain: Double? = null,
): SleepDay {
    val earlier = history.filter { it.date < date }.distinctBy { it.date }.sortedBy { it.date }
    val baseline = baselineOf(earlier, profile, date)
    val recentChanges = earlier.filter { it.date >= date.minus(SLEEP_DEBT_WINDOW_DAYS - 1, DateTimeUnit.DAY) }
        .map { it.sleepDebtChange() }
    val todayChange = sleepDebtChange(segments.main, segments.naps, baseline)
    val debt = sleepDebtBalance(recentChanges + todayChange)
    val previous = earlier.lastOrNull { it.date == date.minus(1, DateTimeUnit.DAY) }?.sleepNeed
    val previousTarget = previous?.duration?.value
    val previousDebt = previous?.breakdown?.debt
    // Today's naps appear as their own credit in tonight's target, not in the debt.
    val asleep = segments.main.value?.timeAsleep
    val carried = if (previousTarget != null && previousDebt != null) {
        carriedSleepDebt(previousDebt, previousTarget - previousDebt, asleep)
    } else {
        carriedSleepDebt(Duration.ZERO, requireNotNull(baseline.value), asleep)
    }
    val need = needOf(baseline, carried, segments.naps, dayStrain, earlier, zone, date)
    val precedingTarget = previous?.takeIf { it.breakdown != null }?.duration
    val consistency = consistencyOf(history, date, zone, segments.main, segments.naps, segments.series.worn)
    val performance = performanceOf(segments.main, precedingTarget ?: baseline, consistency)
    return SleepDay(segments.main, segments.naps, need, debt, performance, consistency)
}

private fun mainSession(date: LocalDate, segmentation: SleepSegmentation, series: AlignedSeries): CoreSession {
    val window = segmentation.window!!
    val onsetSec = (window.onsetMs!! / 1000.0).toLong()
    val offsetSec = (window.offsetMs!! / 1000.0).toLong()
    val epochs = collapseEpochs(onsetSec, segmentation.stages4)
    val cycles = cyclesOf(onsetSec, offsetSec, series)
    val wakes = wakeEvents(onsetSec, segmentation.stages4)
    val firstAsleep = epochs.firstOrNull { it.stage != SleepStage.AWAKE }
    val start = Instant.fromEpochSeconds(onsetSec)
    val latency = if (firstAsleep == null) Duration.ZERO else firstAsleep.start - start
    val efficiency = segmentation.efficiencyPct?.let { pct ->
        coreValue(roundHalfAwayFromZero(pct).toInt(), segmentation.confidence)
    } ?: Metric.absent(AbsentReason.NOT_ENOUGH_DATA)
    return CoreSession(
        id = "main-$date",
        kind = SleepKind.MAIN,
        start = start,
        end = Instant.fromEpochSeconds(offsetSec),
        epochs = epochs,
        cycles = cycles,
        latency = latency,
        efficiency = efficiency,
        wakeEvents = wakes,
        timeInBed = segmentation.inBedSec!!.seconds,
        timeAsleep = segmentation.tstSec!!.seconds,
    )
}

private fun collapseEpochs(onsetSec: Long, stages4: List<String>): List<SleepEpoch> {
    val epochs = ArrayList<SleepEpoch>()
    var i = 0
    while (i < stages4.size) {
        val label = stages4[i]
        var j = i + 1
        while (j < stages4.size && stages4[j] == label) j++
        if (label != "unobserved") {
            epochs.add(
                SleepEpoch(
                    start = Instant.fromEpochSeconds(onsetSec + i),
                    stage = stageOf(label),
                    duration = (j - i).seconds,
                ),
            )
        }
        i = j
    }
    return epochs
}

private fun stageOf(label: String): SleepStage = when (label) {
    "deep" -> SleepStage.DEEP
    "rem" -> SleepStage.REM
    "wake" -> SleepStage.AWAKE
    else -> SleepStage.LIGHT
}

private fun cyclesOf(onsetSec: Long, offsetSec: Long, series: AlignedSeries): List<CoreCycle> {
    val result = detectSleepCycles(series.rrMs, series.rrTsMs, onsetSec.toInt(), offsetSec.toInt())
    return result.cycles.mapIndexed { index, cycle ->
        CoreCycle(
            number = index + 1,
            start = Instant.fromEpochSeconds(onsetSec + cycle.startMin * 60L),
            end = Instant.fromEpochSeconds(onsetSec + cycle.endMin * 60L),
        )
    }
}

private fun wakeEvents(onsetSec: Long, stages4: List<String>): List<WakeEvent> {
    var first = -1
    var last = -1
    for (i in stages4.indices) {
        val asleep = stages4[i] == "light" || stages4[i] == "deep" || stages4[i] == "rem"
        if (asleep) {
            if (first < 0) first = i
            last = i
        }
    }
    if (first < 0 || last <= first) return emptyList()
    val events = ArrayList<WakeEvent>()
    var run = 0
    var runStart = 0
    fun flush() {
        if (run >= kSustainedAwakeningSec) {
            events.add(
                WakeEvent(
                    at = Instant.fromEpochSeconds(onsetSec + runStart),
                    duration = run.seconds,
                ),
            )
        }
        run = 0
    }
    for (i in (first + 1) until last) {
        if (stages4[i] == "wake") {
            if (run == 0) runStart = i
            run++
        } else {
            flush()
        }
    }
    flush()
    return events
}

private fun napSessions(
    date: LocalDate,
    series: AlignedSeries,
    segmentation: SleepSegmentation,
    mask: ImmobilityMask,
): List<CoreSession> {
    val span = segmentation.window?.let { SleepWindowSpan(it.onsetIdx, it.offsetIdx) }
    val wristOff = offWristSpans(series)
    val detected = detectNapsWithMask(series.accel, series.hr, mask, mainSleep = span, wristOff = wristOff)
    val naps = detected.value ?: return emptyList()
    val origin = if (series.accel.isEmpty()) 0L else (series.accel.first().tsMs / 1000.0).toLong()
    return naps.mapIndexed { index, nap ->
        val start = Instant.fromEpochSeconds(origin + nap.startSec)
        val asleep = nap.tstSec.seconds
        val inBed = nap.tibSec.seconds
        val epochs = ArrayList<SleepEpoch>()
        epochs.add(SleepEpoch(start, SleepStage.LIGHT, asleep))
        val remainder = nap.tibSec - nap.tstSec
        if (remainder > 0) {
            epochs.add(
                SleepEpoch(
                    start = start + asleep,
                    stage = SleepStage.AWAKE,
                    duration = remainder.seconds,
                ),
            )
        }
        val efficiencyPct = if (nap.tibSec <= 0) 0.0 else 100.0 * nap.tstSec / nap.tibSec
        CoreSession(
            id = "nap-$date-$index",
            kind = SleepKind.NAP,
            start = start,
            end = start + inBed,
            epochs = epochs,
            cycles = emptyList(),
            latency = Duration.ZERO,
            efficiency = coreValue(roundHalfAwayFromZero(efficiencyPct).toInt(), nap.confidence),
            wakeEvents = emptyList(),
            timeInBed = inBed,
            timeAsleep = asleep,
        )
    }
}

/** Off-wrist runs as absolute `[startSec, endSec)` spans. Heart rate 0 is off-wrist. */
private fun offWristSpans(series: AlignedSeries): List<List<Int>> {
    val spans = ArrayList<List<Int>>()
    var start: Int? = null
    for (i in series.hr.indices) {
        val sec = (series.accel[i].tsMs / 1000.0).toInt()
        if (series.hr[i] <= 0.0) {
            if (start == null) start = sec
        } else if (start != null) {
            spans.add(listOf(start, sec))
            start = null
        }
    }
    if (start != null && series.accel.isNotEmpty()) {
        val last = (series.accel.last().tsMs / 1000.0).toInt() + 1
        spans.add(listOf(start, last))
    }
    return spans
}

private fun baselineOf(history: List<DaySummary>, profile: Profile, date: LocalDate): Metric<Duration> {
    val recent = history.filter { it.date >= date.minus(7, DateTimeUnit.DAY) }.mapNotNull { hoursOf(it) }
    val free = history.filter { it.date.dayOfWeek.isoDayNumber >= 6 }.mapNotNull { hoursOf(it) }
    val estimate = sleepDebt(recent, free)
    val hours = estimate.value?.osdHours ?: return estimatedSleepBaseline(profile.ageOn(date))
    return coreValue(roundHalfAwayFromZero(hours.coerceIn(7.0, 9.5) * 3600).toLong().seconds, estimate.confidence)
}

private fun hoursOf(day: DaySummary): Double? = day.sleep.value?.timeAsleep?.let { it.inWholeSeconds / 3600.0 }

private fun needOf(
    baseline: Metric<Duration>,
    carried: Duration,
    naps: List<CoreSession>,
    dayStrain: Double?,
    history: List<DaySummary>,
    zone: TimeZone,
    date: LocalDate,
): SleepNeed {
    val napCredit = naps.fold(Duration.ZERO) { total, nap -> total + nap.timeAsleep }
    val strain = strainSleepBonus(dayStrain ?: 0.0)
    val breakdown = SleepNeedBreakdown(baseline, carried, strain.toLong().seconds, napCredit)
    val need = sleepNeed(
        requireNotNull(baseline.value).inWholeSeconds.toDouble(),
        carried.inWholeSeconds.toDouble(),
        dayStrain ?: 0.0,
        napCredit.inWholeSeconds.toDouble(),
    )
    val seconds = requireNotNull(need.value).needSec
    val confidence = maxOf(baseline.confidence, coreConfidence(need.confidence))
    val duration = Metric.of(roundHalfAwayFromZero(seconds).toLong().seconds, confidence)
    return SleepNeed(duration, bedtimeOf(seconds, history, zone, date), breakdown)
}

private fun bedtimeOf(needSec: Double, history: List<DaySummary>, zone: TimeZone, date: LocalDate): Instant? {
    val wakes = ArrayList<Double>()
    val efficiencies = ArrayList<Double>()
    for (day in history) {
        val session = day.sleep.value ?: continue
        val local = session.end.toLocalDateTime(zone)
        wakes.add((local.hour * 60 + local.minute).toDouble())
        val eff = session.efficiency.value ?: continue
        efficiencies.add(eff.toDouble())
    }
    if (wakes.isEmpty() || efficiencies.isEmpty()) return null
    val wake = medianOf(wakes) ?: return null
    val efficiency = medianOf(efficiencies) ?: return null
    val bed = recommendedBedtime(needSec, wake, efficiency).value ?: return null
    val bedMin = bed.bedtimeMinOfDay
    val bedDate = if (bedMin > wake) date else date.plus(1, DateTimeUnit.DAY)
    val minute = bedMin.toInt()
    return bedDate.atTime(minute / 60, minute % 60).toInstant(zone)
}

private fun medianOf(values: List<Double>): Double? {
    if (values.isEmpty()) return null
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
}

private fun performanceOf(
    main: Metric<CoreSession>,
    need: Metric<Duration>,
    consistency: SleepConsistency,
): SleepPerformance {
    val asleep = main.value?.timeAsleep
    val needDuration = need.value
    if (asleep == null) {
        return SleepPerformance(Metric.absent(main.absentReason ?: AbsentReason.NO_SLEEP))
    }
    if (needDuration == null) {
        return SleepPerformance(Metric.absent(need.absentReason ?: AbsentReason.NOT_ENOUGH_DATA))
    }
    val metric = sleepPerformance(asleep.inWholeSeconds.toDouble(), needDuration.inWholeSeconds.toDouble())
    val hours = metric.value?.pct ?: return SleepPerformance(Metric.absent(reasonFromNote(metric.note)))
    val efficiency = main.value?.efficiency?.value?.toDouble()
    val pct = blendedSleepPerformance(hours, efficiency, consistency.index.value)
    val confidence = maxOf(main.confidence, need.confidence, coreConfidence(metric.confidence))
    return SleepPerformance(Metric.of(roundHalfAwayFromZero(pct).toInt(), confidence))
}

private fun consistencyOf(
    history: List<DaySummary>,
    date: LocalDate,
    zone: TimeZone,
    main: Metric<CoreSession>,
    naps: List<CoreSession>,
    worn: Boolean,
): SleepConsistency {
    val days = (history.map { it.date } + date).distinct().sorted()
    if (days.size < 2) {
        return SleepConsistency(Metric.absent(AbsentReason.NOT_ENOUGH_DATA))
    }
    val indexOf = days.withIndex().associate { it.value to it.index }
    val asleep = Array(days.size) { BooleanArray(1440) }
    val valid = Array(days.size) { BooleanArray(1440) { true } }
    for (day in history) {
        val slot = indexOf[day.date] ?: continue
        if (day.sleep.absentReason == AbsentReason.NOT_WORN) {
            valid[slot].fill(false)
            continue
        }
        val session = day.sleep.value ?: continue
        paint(session, days, asleep, valid, zone)
        for (nap in day.naps) paint(nap, days, asleep, valid, zone)
    }
    val today = indexOf[date]
    if (today != null) {
        if (!worn) {
            // Without readings only a night the user entered is known; the rest of the day stays unobserved.
            valid[today].fill(false)
            main.value?.takeIf { it.isEntered }?.let { paint(it, days, asleep, valid, zone) }
            for (nap in naps) if (nap.isEntered) paint(nap, days, asleep, valid, zone)
        } else {
            val session = main.value
            if (session != null) {
                paint(session, days, asleep, valid, zone)
                for (nap in naps) paint(nap, days, asleep, valid, zone)
            }
        }
    }
    val flat = ArrayList<Boolean>(days.size * 1440)
    val mask = ArrayList<Boolean>(days.size * 1440)
    for (d in days.indices) {
        for (m in 0 until 1440) {
            flat.add(asleep[d][m])
            mask.add(valid[d][m])
        }
    }
    val sri = phillipsSri(flat, epochsPerDay = 1440, valid = mask, minPairCases = 240)
    val value = sri.value ?: return SleepConsistency(Metric.absent(reasonFromNote(sri.note)))
    return SleepConsistency(coreValue((value.sri + 100.0) / 2.0, sri.confidence))
}

private fun paint(
    session: CoreSession,
    days: List<LocalDate>,
    asleep: Array<BooleanArray>,
    valid: Array<BooleanArray>,
    zone: TimeZone,
) {
    val indexOf = days.withIndex().associate { it.value to it.index }
    var t = session.start
    val end = session.end
    while (t < end) {
        val local = t.toLocalDateTime(zone)
        val slot = indexOf[local.date]
        if (slot != null) {
            val minute = local.hour * 60 + local.minute
            // A night with no stages (entered by hand or imported) counts as asleep throughout.
            val stage = if (session.epochs.isEmpty()) SleepStage.LIGHT else stageAt(session, t)
            if (stage != null && stage != SleepStage.AWAKE) asleep[slot][minute] = true
            valid[slot][minute] = true
        }
        t += 60.seconds
    }
}

private fun stageAt(session: CoreSession, at: Instant): SleepStage? {
    for (epoch in session.epochs) {
        val end = epoch.start + epoch.duration
        if (at >= epoch.start && at < end) return epoch.stage
    }
    return null
}

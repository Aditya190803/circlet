package app.circlet.analytics.insight

import app.circlet.analytics.motion.phoneStepsPerMinute
import app.circlet.analytics.strain.CalorieProfile
import app.circlet.analytics.strain.Calories
import app.circlet.analytics.strain.calorieSex
import app.circlet.analytics.strain.resolveMaxHr
import app.circlet.analytics.strain.strainCurveFromSeries
import app.circlet.core.DaySummary
import app.circlet.core.HALF_HOURS_PER_DAY
import app.circlet.core.Profile
import app.circlet.core.StepReading
import app.circlet.core.ageOn
import kotlin.math.roundToInt
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private const val SLOT_MINUTES = 30

/** Steps inside each half hour, from the first slot with a reading to the last. Null when the day has no count. */
internal fun stepsByHalfHour(day: DaySummary, readings: List<StepReading>, zone: TimeZone): List<Double?>? {
    val total = day.steps.count.value ?: return null
    fun slotOf(epochMs: Long): Int? {
        val local = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone)
        return if (local.date == day.date) (local.hour * 60 + local.minute) / SLOT_MINUTES else null
    }
    val slots = arrayOfNulls<Double>(HALF_HOURS_PER_DAY)
    val covered = readings.mapNotNull { slotOf(it.epochMs) }
    if (covered.isEmpty()) return null
    for (slot in covered.min()..covered.max()) slots[slot] = 0.0
    for ((minute, steps) in phoneStepsPerMinute(readings)) {
        val slot = slotOf(minute * 60_000L) ?: continue
        slots[slot] = (slots[slot] ?: 0.0) + steps
    }
    return slots.asList().wholeUpTo(total)
}

/** Energy burned inside each half hour, resting energy included. Null when the day has no figure to split. */
internal fun caloriesByHalfHour(day: DaySummary, profile: Profile): List<Double?>? {
    val total = day.calories.value ?: return null
    val minutes = day.minuteBpm() ?: return null
    val resting = day.heart.resting.bpm.value?.toDouble() ?: return null
    val maxHr = resolveMaxHr(profile, day.date) ?: return null
    val body = CalorieProfile(
        profile.weightKg ?: return null,
        profile.heightCm ?: return null,
        profile.ageOn(day.date)?.toDouble() ?: return null,
        calorieSex(profile.sex),
    )
    return minutes.chunked(SLOT_MINUTES)
        .map { slot -> Calories.dailyEnergy(slot, body, maxHr, resting, dayMinutes = SLOT_MINUTES)?.total }
        .wholeUpTo(total)
        // Resting energy is never zero, so an empty slot is one the day has not reached yet.
        .map { kcal -> kcal?.takeIf { it > 0 } }
}

/**
 * The strain score reached by the end of each half hour, while the strap was worn.
 * The stored minutes are rounded, so the curve is scaled to end on the day's own score.
 */
internal fun strainByHalfHour(day: DaySummary, profile: Profile): List<Double?>? {
    val score = day.strain.score.value ?: return null
    val minutes = day.minuteBpm() ?: return null
    val resting = day.heart.resting.bpm.value?.toDouble() ?: return null
    val maxHr = resolveMaxHr(profile, day.date)
    var curve = strainCurveFromSeries(minutes, resting, maxHr) ?: return null
    if (curve.last() <= 0.0 && score > 0.0) {
        // heartRateByMinute rounds to integer bpm, so active minutes just above the cutoff can
        // round below it. Retry with +0.5 bpm (maximum downward rounding error) when that zeroes the curve.
        val nudged = minutes.map { if (it > 0.0) it + 0.5 else 0.0 }
        curve = strainCurveFromSeries(nudged, resting, maxHr) ?: return null
    }
    val end = curve.last()
    if (end <= 0.0 && score > 0.0) return null
    val scale = if (end > 0.0) score / end else 1.0
    val firstSlot = minutes.indexOfFirst { it > 0 } / SLOT_MINUTES
    val lastSlot = minutes.indexOfLast { it > 0 } / SLOT_MINUTES
    return List(HALF_HOURS_PER_DAY) { slot ->
        if (slot in firstSlot..lastSlot) (curve[(slot + 1) * SLOT_MINUTES - 1] * scale).coerceIn(0.0, 21.0) else null
    }
}

private fun DaySummary.minuteBpm(): List<Double>? =
    heartRateByMinute.takeIf { it.size == HALF_HOURS_PER_DAY * SLOT_MINUTES }?.map { it?.toDouble() ?: 0.0 }

/** Whole numbers whose running sum follows the exact one and stops at [total], so the slots agree with the day. */
private fun List<Double?>.wholeUpTo(total: Int): List<Double?> {
    var exact = 0.0
    var given = 0
    return map { value ->
        if (value == null) return@map null
        exact += value
        val through = minOf(exact.roundToInt(), total)
        (through - given).toDouble().also { given = through }
    }
}

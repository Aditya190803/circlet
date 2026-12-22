package app.circlet.core

import kotlin.time.Instant

/** Thirty-minute slots in a day. Slot 0 is 00:00 to 00:30. */
const val HALF_HOURS_PER_DAY = 48

/** How many earlier days make the usual day. */
const val TYPICAL_DAYS = 14

/** Fewer earlier days than this with a reading in a slot do not make a usual value for it. */
private const val TYPICAL_MIN_DAYS = 3

/** The usual day: the mean of each slot over [days], where enough of them have it. */
fun typicalSlots(days: List<List<Double?>>): List<Double?> = List(HALF_HOURS_PER_DAY) { slot ->
    days.mapNotNull { it.getOrNull(slot) }.takeIf { it.size >= TYPICAL_MIN_DAYS }?.average()
}

/** The metrics that move through the day. The others have one value per day or night. */
val HALF_HOUR_KINDS = listOf(MetricKind.STEPS, MetricKind.CALORIES, MetricKind.STRAIN, MetricKind.STRESS)

/** The average stress score in each half hour after [dayStart], null where nothing was scored. */
fun stressByHalfHour(timeline: List<StressPoint>, dayStart: Instant): List<Double?> {
    val bySlot = timeline.groupBy { (it.at - dayStart).inWholeSeconds.floorDiv(1_800L) }
    return List(HALF_HOURS_PER_DAY) { slot -> bySlot[slot.toLong()]?.map { it.score }?.average() }
}

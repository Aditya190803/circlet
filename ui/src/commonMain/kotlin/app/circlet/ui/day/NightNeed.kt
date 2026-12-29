package app.circlet.ui.day

import app.circlet.core.DaySummary
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus

/**
 * The sleep [day]'s night was asked for: the target set the evening before, or the baseline need without one.
 * Days stored before targets were broken down hold only the target, which is then the best there is.
 * [DaySummary.sleepNeed] is the need of the night still to come, so it never judges the one behind it.
 */
fun nightNeed(day: DaySummary, earlier: List<DaySummary>): Duration? {
    val evening = earlier.lastOrNull { it.date == day.date.minus(1, DateTimeUnit.DAY) }?.sleepNeed
    return evening?.takeIf { it.breakdown != null }?.duration?.value
        ?: day.sleepNeed.breakdown?.baseline?.value
        ?: evening?.duration?.value
}

/** Time asleep as a share of [nightNeed], from 0 to 100. Sleep performance also weighs efficiency and consistency, so the two differ. */
fun hoursOfNeed(day: DaySummary, earlier: List<DaySummary>): Int? {
    val asleep = day.sleep.value?.timeAsleep ?: return null
    val need = nightNeed(day, earlier)?.takeIf { it.isPositive() } ?: return null
    return (asleep / need * 100).roundToInt().coerceIn(0, 100)
}

/** What the night came to. The score holds efficiency and consistency too, so long hours with a low score are explained by those. */
internal fun nightVerdict(score: Int, hours: Int?): String = when {
    hours == null -> "Scored from your hours, efficiency and consistency."
    hours >= 100 && score < 85 -> "You slept long enough. Time awake or changing hours held the score down."
    hours >= 100 -> "You met your sleep need."
    hours >= 85 -> "You got most of the sleep you needed."
    hours >= 70 -> "You fell short of your sleep need."
    else -> "You fell well short of your sleep need."
}

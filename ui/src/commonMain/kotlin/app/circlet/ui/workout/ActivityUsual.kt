package app.circlet.ui.workout

import app.circlet.core.Activity
import app.circlet.ui.day.average
import kotlinx.coroutines.flow.map
import kotlin.time.Duration.Companion.days

private const val USUAL_DAYS = 30
private const val ENOUGH_TO_COMPARE = 3

/** What this sport usually comes to for the user. [zoneShares] is the average share of each zone, 0 to 5. */
data class ActivityUsual(val count: Int, val strain: Double?, val calories: Double?, val averageBpm: Double?, val zoneShares: List<Float>)

private fun Activity.zoneShares(): List<Float>? = zoneMinutes?.minutes?.takeIf { it.sum() > 0 }?.let { all -> all.map { it.toFloat() / all.sum() } }

/** The averages of the same sport over the 30 days before [activity], or null with fewer than three to go on. */
fun usualFor(activity: Activity, all: List<Activity>): ActivityUsual? {
    val from = activity.start - USUAL_DAYS.days
    val past = all.filter { it.sport == activity.sport && it.id != activity.id && it.start >= from && it.start < activity.start }
    if (past.size < ENOUGH_TO_COMPARE) return null
    fun mean(values: List<Double>) = values.takeIf { it.size >= ENOUGH_TO_COMPARE }?.average()
    val shares = past.mapNotNull { it.zoneShares() }
    return ActivityUsual(
        past.size,
        mean(past.mapNotNull { it.strain.value }),
        mean(past.mapNotNull { it.calories.value?.toDouble() }),
        mean(past.mapNotNull { it.averageHeartRateBpm.value?.toDouble() }),
        if (shares.size < ENOUGH_TO_COMPARE) emptyList() else List(6) { zone -> shares.map { it[zone] }.average().toFloat() },
    )
}

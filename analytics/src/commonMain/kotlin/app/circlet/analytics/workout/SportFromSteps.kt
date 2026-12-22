package app.circlet.analytics.workout

import app.circlet.analytics.support.median
import app.circlet.core.Sport

// The strap samples once a second, too slowly to tell one sport from another. The phone's step
// counter can tell walking and running: published cadence bands put purposeful walking from
// about 40 steps a minute and running from about 140 (Tudor-Locke et al. 2019).

/** Averaged over the whole bout, so stops at crossings count; gym work between sets stays under it. */
private const val WALKING_AVERAGE_SPM = 45.0
private const val STEPPING_SPM = 60.0
private const val RUNNING_SPM = 140.0

/**
 * Walking or running, when the phone counted enough steps through the bout; otherwise null.
 * A phone left on a desk counts nothing, so no steps never means "not a walk".
 */
internal fun sportFromSteps(stepsPerMinute: Map<Long, Double>, startSec: Int, endSec: Int): Sport? {
    val cadence = ((startSec / 60L)..(endSec / 60L)).map { stepsPerMinute[it] ?: 0.0 }
    if (cadence.average() < WALKING_AVERAGE_SPM) return null
    val stepping = median(cadence.filter { it >= STEPPING_SPM }) ?: return Sport.WALKING
    return if (stepping >= RUNNING_SPM) Sport.RUNNING else Sport.WALKING
}

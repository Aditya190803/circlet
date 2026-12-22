package app.circlet.ui.more

/** Where a paced breath is. [fill] is 0 for empty lungs and 1 for full, [index] counts breaths from 0. */
data class BreathePhase(val inhaling: Boolean, val fill: Float, val index: Int)

/**
 * What a session is for. [inhaleShare] is the part of each breath spent breathing in: a longer breath
 * out slows the heart, a longer breath in wakes it up. The quickest pace stays well short of over-breathing.
 */
enum class BreatheMode(val paces: List<Double>, val pace: Int, val inhaleShare: Double) {
    BALANCE(listOf(4.5, 5.5, 6.0, 7.0), 2, 0.5),
    RELAX(listOf(4.0, 5.0, 6.0), 2, 0.4),
    ENERGISE(listOf(10.0, 12.0, 14.0), 1, 0.6),
}

/** Inhale takes the first [inhaleShare] of each breath and exhale the rest. */
fun phaseAt(elapsedMs: Long, breathsPerMin: Double, inhaleShare: Double = 0.5): BreathePhase {
    require(breathsPerMin > 0) { "breaths per minute must be positive" }
    val cycleMs = 60_000.0 / breathsPerMin
    val elapsed = elapsedMs.coerceAtLeast(0).toDouble()
    val index = (elapsed / cycleMs).toInt()
    val within = (elapsed - index * cycleMs) / cycleMs
    return if (within < inhaleShare) {
        BreathePhase(inhaling = true, fill = (within / inhaleShare).toFloat(), index = index)
    } else {
        BreathePhase(inhaling = false, fill = ((1.0 - within) / (1.0 - inhaleShare)).toFloat().coerceAtLeast(0f), index = index)
    }
}

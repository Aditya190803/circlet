package app.circlet.strap.find

import kotlin.math.abs
import kotlin.time.Instant

/** Double taps in a row that ring the phone. */
internal const val FIND_PHONE_TAPS = 3

/** Each double tap must come at least this long after the one before, so one tap the strap reports twice counts once. */
internal const val FIND_PHONE_MIN_GAP_MILLIS = 700L

/** Each double tap must come within this long of the one before. */
internal const val FIND_PHONE_WINDOW_MILLIS = 6_000L

/** A tap the strap stamped further from the phone's clock than this is a replay from a reconnect, not a press now. */
internal const val FIND_PHONE_FRESH_MILLIS = 30_000L

/** For this long after the strap buzzes for an alarm, a double tap belongs to the alarm. */
internal const val FIND_PHONE_ALARM_HOLD_MILLIS = 120_000L

/** What a double tap did to find my phone. [ARMED] is a counted tap short of [FIND_PHONE_TAPS]. [IGNORED] leaves the tap to its usual action. */
internal enum class FindTap { IGNORED, ARMED, RING, STOP }

/** What the strap reported about itself when the tap arrived. Null is unknown. */
internal data class TapContext(
    val enabled: Boolean,
    val tappedAt: Instant,
    val now: Instant,
    val onWrist: Boolean?,
    val charging: Boolean?,
    val alarmBuzzedAt: Instant?,
)

/**
 * [FIND_PHONE_TAPS] double taps on the strap, each between [FIND_PHONE_MIN_GAP_MILLIS] and
 * [FIND_PHONE_WINDOW_MILLIS] after the one before, ring the phone. A tap is never counted when it is stale, when the band is off the wrist or charging,
 * or just after an alarm buzz. While the phone rings, any double tap stops it, even with the feature off.
 * The gap is measured on the phone's clock: the strap stamps events in whole seconds.
 */
internal class FindPhoneGate {
    private var lastAt: Instant? = null
    private var counted = 0

    var ringing: Boolean = false
        private set

    fun tap(tap: TapContext): FindTap {
        if (ringing) {
            ringing = false
            reset()
            return FindTap.STOP
        }
        if (!counts(tap)) {
            reset()
            return FindTap.IGNORED
        }
        val gap = lastAt?.let { (tap.now - it).inWholeMilliseconds }
        if (gap != null && gap < FIND_PHONE_MIN_GAP_MILLIS) return FindTap.IGNORED
        counted = if (gap != null && gap <= FIND_PHONE_WINDOW_MILLIS) counted + 1 else 1
        lastAt = tap.now
        if (counted < FIND_PHONE_TAPS) return FindTap.ARMED
        reset()
        ringing = true
        return FindTap.RING
    }

    /** The phone stopped ringing on its own or from the phone. */
    fun stopped() {
        ringing = false
    }

    private fun reset() {
        lastAt = null
        counted = 0
    }

    private fun counts(tap: TapContext): Boolean {
        if (!tap.enabled) return false
        if (abs((tap.now - tap.tappedAt).inWholeMilliseconds) > FIND_PHONE_FRESH_MILLIS) return false
        if (tap.onWrist == false || tap.charging == true) return false
        val alarm = tap.alarmBuzzedAt ?: return true
        val sinceAlarm = (tap.now - alarm).inWholeMilliseconds
        return sinceAlarm !in 0..FIND_PHONE_ALARM_HOLD_MILLIS
    }
}

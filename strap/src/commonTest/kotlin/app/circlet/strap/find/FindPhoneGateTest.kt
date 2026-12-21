package app.circlet.strap.find

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class FindPhoneGateTest {
    private val start = Instant.fromEpochSeconds(1_800_000_000)

    private fun at(offset: Duration, enabled: Boolean = true, onWrist: Boolean? = true, charging: Boolean? = false, alarm: Instant? = null) =
        TapContext(enabled, tappedAt = start + offset, now = start + offset, onWrist = onWrist, charging = charging, alarmBuzzedAt = alarm)

    @Test
    fun twoDoubleTapsInTheWindowRing() {
        val gate = FindPhoneGate()
        assertEquals(FindTap.ARMED, gate.tap(at(Duration.ZERO)))
        assertEquals(FindTap.RING, gate.tap(at(3.seconds)))
        assertTrue(gate.ringing)
    }

    @Test
    fun oneDoubleTapNeverRings() {
        val gate = FindPhoneGate()
        assertEquals(FindTap.ARMED, gate.tap(at(Duration.ZERO)))
        assertFalse(gate.ringing)
    }

    @Test
    fun aSecondTapAfterTheWindowStartsOver() {
        val gate = FindPhoneGate()
        gate.tap(at(Duration.ZERO))
        assertEquals(FindTap.ARMED, gate.tap(at(7.seconds)))
        assertEquals(FindTap.RING, gate.tap(at(9.seconds)))
    }

    @Test
    fun aRepeatInsideTheMinimumGapIsNotASecondTap() {
        val gate = FindPhoneGate()
        gate.tap(at(Duration.ZERO))
        assertEquals(FindTap.IGNORED, gate.tap(at(200.milliseconds)))
        assertEquals(FindTap.RING, gate.tap(at(2.seconds)))
    }

    @Test
    fun anyDoubleTapStopsTheRinging() {
        val gate = FindPhoneGate()
        gate.tap(at(Duration.ZERO))
        gate.tap(at(2.seconds))
        assertEquals(FindTap.STOP, gate.tap(at(10.seconds, enabled = false, onWrist = false)))
        assertFalse(gate.ringing)
    }

    @Test
    fun switchedOffIgnoresTaps() {
        val gate = FindPhoneGate()
        assertEquals(FindTap.IGNORED, gate.tap(at(Duration.ZERO, enabled = false)))
        assertEquals(FindTap.IGNORED, gate.tap(at(2.seconds, enabled = false)))
    }

    @Test
    fun offWristOrChargingTapsDoNotCountAndBreakAPair() {
        val gate = FindPhoneGate()
        assertEquals(FindTap.IGNORED, gate.tap(at(Duration.ZERO, onWrist = false)))
        assertEquals(FindTap.IGNORED, gate.tap(at(1.seconds, charging = true)))
        gate.tap(at(2.seconds))
        assertEquals(FindTap.IGNORED, gate.tap(at(4.seconds, onWrist = false)))
        assertEquals(FindTap.ARMED, gate.tap(at(5.seconds)))
    }

    @Test
    fun unknownWristStateStillCounts() {
        val gate = FindPhoneGate()
        gate.tap(at(Duration.ZERO, onWrist = null, charging = null))
        assertEquals(FindTap.RING, gate.tap(at(2.seconds, onWrist = null, charging = null)))
    }

    @Test
    fun staleTapsReplayedOnReconnectDoNotCount() {
        val gate = FindPhoneGate()
        val now = start + 5.minutes
        val replay = { offset: Duration -> TapContext(true, start + offset, now + offset, true, false, null) }
        assertEquals(FindTap.IGNORED, gate.tap(replay(Duration.ZERO)))
        assertEquals(FindTap.IGNORED, gate.tap(replay(2.seconds)))
        assertFalse(gate.ringing)
    }

    @Test
    fun tapsJustAfterAnAlarmBuzzBelongToTheAlarm() {
        val gate = FindPhoneGate()
        assertEquals(FindTap.IGNORED, gate.tap(at(Duration.ZERO, alarm = start - 30.seconds)))
        assertEquals(FindTap.IGNORED, gate.tap(at(2.seconds, alarm = start - 30.seconds)))
        assertEquals(FindTap.ARMED, gate.tap(at(3.minutes, alarm = start - 30.seconds)))
    }

    @Test
    fun stoppedFromThePhoneLetsTheNextPairRingAgain() {
        val gate = FindPhoneGate()
        gate.tap(at(Duration.ZERO))
        gate.tap(at(2.seconds))
        gate.stopped()
        assertEquals(FindTap.ARMED, gate.tap(at(20.seconds)))
        assertEquals(FindTap.RING, gate.tap(at(22.seconds)))
    }
}

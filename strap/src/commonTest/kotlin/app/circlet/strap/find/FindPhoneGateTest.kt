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

    private fun ringAt(gate: FindPhoneGate, from: Duration) {
        gate.tap(at(from))
        gate.tap(at(from + 2.seconds))
        assertEquals(FindTap.RING, gate.tap(at(from + 4.seconds)))
    }

    @Test
    fun threeDoubleTapsInARowRing() {
        val gate = FindPhoneGate()
        assertEquals(FindTap.ARMED, gate.tap(at(Duration.ZERO)))
        assertEquals(FindTap.ARMED, gate.tap(at(3.seconds)))
        assertEquals(FindTap.RING, gate.tap(at(6.seconds)))
        assertTrue(gate.ringing)
    }

    @Test
    fun twoDoubleTapsNeverRing() {
        val gate = FindPhoneGate()
        gate.tap(at(Duration.ZERO))
        assertEquals(FindTap.ARMED, gate.tap(at(2.seconds)))
        assertFalse(gate.ringing)
        assertEquals(FindTap.ARMED, gate.tap(at(20.seconds)))
        assertFalse(gate.ringing)
    }

    @Test
    fun aLongPauseStartsTheCountOver() {
        val gate = FindPhoneGate()
        gate.tap(at(Duration.ZERO))
        gate.tap(at(2.seconds))
        assertEquals(FindTap.ARMED, gate.tap(at(9.seconds)))
        assertEquals(FindTap.ARMED, gate.tap(at(11.seconds)))
        assertEquals(FindTap.RING, gate.tap(at(13.seconds)))
    }

    @Test
    fun aRepeatInsideTheMinimumGapCountsOnce() {
        val gate = FindPhoneGate()
        gate.tap(at(Duration.ZERO))
        assertEquals(FindTap.IGNORED, gate.tap(at(200.milliseconds)))
        assertEquals(FindTap.ARMED, gate.tap(at(2.seconds)))
        assertEquals(FindTap.RING, gate.tap(at(4.seconds)))
    }

    @Test
    fun anyDoubleTapStopsTheRinging() {
        val gate = FindPhoneGate()
        ringAt(gate, Duration.ZERO)
        assertEquals(FindTap.STOP, gate.tap(at(10.seconds, enabled = false, onWrist = false)))
        assertFalse(gate.ringing)
    }

    @Test
    fun switchedOffIgnoresTaps() {
        val gate = FindPhoneGate()
        repeat(3) { assertEquals(FindTap.IGNORED, gate.tap(at((it * 2).seconds, enabled = false))) }
        assertFalse(gate.ringing)
    }

    @Test
    fun offWristOrChargingTapsDoNotCountAndBreakTheRun() {
        val gate = FindPhoneGate()
        assertEquals(FindTap.IGNORED, gate.tap(at(Duration.ZERO, onWrist = false)))
        assertEquals(FindTap.IGNORED, gate.tap(at(1.seconds, charging = true)))
        gate.tap(at(2.seconds))
        gate.tap(at(4.seconds))
        assertEquals(FindTap.IGNORED, gate.tap(at(6.seconds, onWrist = false)))
        assertEquals(FindTap.ARMED, gate.tap(at(7.seconds)))
        assertFalse(gate.ringing)
    }

    @Test
    fun unknownWristStateStillCounts() {
        val gate = FindPhoneGate()
        gate.tap(at(Duration.ZERO, onWrist = null, charging = null))
        gate.tap(at(2.seconds, onWrist = null, charging = null))
        assertEquals(FindTap.RING, gate.tap(at(4.seconds, onWrist = null, charging = null)))
    }

    @Test
    fun staleTapsReplayedOnReconnectDoNotCount() {
        val gate = FindPhoneGate()
        val now = start + 5.minutes
        val replay = { offset: Duration -> TapContext(true, start + offset, now + offset, true, false, null) }
        repeat(3) { assertEquals(FindTap.IGNORED, gate.tap(replay((it * 2).seconds))) }
        assertFalse(gate.ringing)
    }

    @Test
    fun tapsJustAfterAnAlarmBuzzBelongToTheAlarm() {
        val gate = FindPhoneGate()
        val alarm = start - 30.seconds
        repeat(3) { assertEquals(FindTap.IGNORED, gate.tap(at((it * 2).seconds, alarm = alarm))) }
        assertEquals(FindTap.ARMED, gate.tap(at(3.minutes, alarm = alarm)))
    }

    @Test
    fun stoppedFromThePhoneLetsTheNextRunRingAgain() {
        val gate = FindPhoneGate()
        ringAt(gate, Duration.ZERO)
        gate.stopped()
        ringAt(gate, 20.seconds)
    }
}

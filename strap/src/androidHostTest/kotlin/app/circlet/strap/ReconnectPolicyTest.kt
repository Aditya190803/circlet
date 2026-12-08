package app.circlet.strap

import app.circlet.strap.link.Backoff
import app.circlet.strap.link.ReconnectAction
import app.circlet.strap.link.ReconnectPolicy
import app.circlet.strap.sync.DrainSchedule
import app.circlet.strap.sync.DrainTrigger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectPolicyTest {
    @Test
    fun unpairedDoesNothing() {
        assertEquals(ReconnectAction.NONE, decide(paired = false, bluetoothOn = true, connected = false))
    }

    @Test
    fun bluetoothOffWaitsForTheRadio() {
        assertEquals(
            ReconnectAction.WAIT_FOR_RADIO,
            decide(paired = true, bluetoothOn = false, connected = false),
        )
    }

    @Test
    fun aDropWithNoAttemptStartsAutoConnect() {
        assertEquals(
            ReconnectAction.AUTO_CONNECT,
            decide(paired = true, bluetoothOn = true, connected = false, attemptRunning = null),
        )
    }

    @Test
    fun aYoungAttemptIsLeftAlone() {
        assertEquals(
            ReconnectAction.NONE,
            decide(paired = true, bluetoothOn = true, connected = false, attemptRunning = 1.minutes),
        )
    }

    @Test
    fun aStaleAttemptIsRenewed() {
        assertEquals(
            ReconnectAction.RENEW,
            decide(
                paired = true,
                bluetoothOn = true,
                connected = false,
                attemptRunning = ReconnectPolicy.STALE_ATTEMPT,
            ),
        )
    }

    @Test
    fun silenceOnALiveLinkIsRenewed() {
        assertEquals(
            ReconnectAction.RENEW,
            decide(paired = true, bluetoothOn = true, connected = true, silentFor = ReconnectPolicy.LIVENESS),
        )
    }

    @Test
    fun aQuietButFreshLinkStaysUp() {
        assertEquals(
            ReconnectAction.NONE,
            decide(paired = true, bluetoothOn = true, connected = true, silentFor = 30.seconds),
        )
    }

    @Test
    fun backoffCapsAtThirtySeconds() {
        assertEquals(2.seconds, Backoff.delay(1))
        assertEquals(4.seconds, Backoff.delay(2))
        assertEquals(8.seconds, Backoff.delay(3))
        assertEquals(16.seconds, Backoff.delay(4))
        assertEquals(30.seconds, Backoff.delay(5))
        assertEquals(30.seconds, Backoff.delay(9))
    }

    @Test
    fun promptAndPeriodicDrainsAreFloored() {
        val start = Instant.parse("2026-10-12T00:00:00Z")
        assertTrue(DrainSchedule.due(DrainTrigger.MANUAL, start, start))
        assertTrue(DrainSchedule.due(DrainTrigger.CONNECT, start, start))
        assertFalse(DrainSchedule.due(DrainTrigger.PROMPT, start + 89.seconds, start))
        assertTrue(DrainSchedule.due(DrainTrigger.PROMPT, start + 90.seconds, start))
        assertFalse(DrainSchedule.due(DrainTrigger.PERIODIC, start + 14.minutes, start))
        assertTrue(DrainSchedule.due(DrainTrigger.PERIODIC, start + 14.minutes + 30.seconds, start))
        assertFalse(DrainSchedule.due(DrainTrigger.FOREGROUND, start + 59.seconds, start))
        assertTrue(DrainSchedule.due(DrainTrigger.FOREGROUND, start + 60.seconds, start))
    }

    private fun decide(
        paired: Boolean,
        bluetoothOn: Boolean,
        connected: Boolean,
        attemptRunning: Duration? = null,
        silentFor: Duration? = null,
    ): ReconnectAction = ReconnectPolicy.decide(paired, bluetoothOn, connected, attemptRunning, silentFor)
}

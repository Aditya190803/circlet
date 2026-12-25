package app.circlet.ui.more

import app.circlet.core.CloudSyncState
import app.circlet.core.LinkState
import app.circlet.core.MassUnit
import app.circlet.core.Profile
import app.circlet.core.Sex
import app.circlet.core.StrapState
import app.circlet.ui.day.withLiveMinutes
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoreFactsTest {
    private val now = Instant.parse("2026-12-22T12:00:00Z")
    private val today = LocalDate(2026, 12, 22)

    @Test
    fun strapLineSaysWhatTheStrapIsDoing() {
        assertEquals("Connected · charging", strapLine(StrapState(link = LinkState.CONNECTED, charging = true), now))
        assertEquals("Off wrist", strapLine(StrapState(link = LinkState.CONNECTED, onWrist = false), now))
        assertTrue(strapLine(StrapState(link = LinkState.DISCONNECTED, lastSync = now - 2.hours), now).startsWith("Offline · synced "))
    }

    @Test
    fun profileLineLeavesOutWhatIsMissing() {
        val full = Profile(null, 30, Sex.MALE, 180.0, 80.0, null, emptyList())
        assertEquals("30 years · 180 cm · 80 kg", profileLine(full, MassUnit.KILOGRAM, today))
        assertEquals("30 years · 5 ft 11 in · 176 lb", profileLine(full, MassUnit.POUND, today))
        assertEquals("30 years · 176 lb", profileLine(full.copy(heightCm = null), MassUnit.POUND, today))
        assertNull(profileLine(full.copy(ageYears = null, heightCm = null, weightKg = null), MassUnit.KILOGRAM, today))
    }

    @Test
    fun cloudLineShowsWhetherHistoryIsSafe() {
        assertNull(cloudLine(CloudSyncState(supported = false), now))
        assertEquals("Not backed up", cloudLine(CloudSyncState(), now))
        assertEquals("Needs attention", cloudLine(CloudSyncState(signedIn = true, message = "Sign in again"), now))
        assertEquals("Signed in", cloudLine(CloudSyncState(signedIn = true), now))
    }

    @Test
    fun aNewBeatInTheSameMinuteLeavesTheHeartLineAlone() {
        val synced = List(1440) { if (it < 600) 60 else null }
        val before = withLiveMinutes(synced, mapOf(600 to 70, 601 to 80))
        assertEquals(before, withLiveMinutes(synced, mapOf(600 to 70, 601 to 95)))
        assertEquals(70, before[600])
        assertNull(before[601])
        assertEquals(80, withLiveMinutes(synced, mapOf(600 to 70, 601 to 80, 602 to 82))[601])
    }
}

package app.circlet.strap

import app.circlet.strap.link.LinkAttempts
import app.circlet.strap.link.RestoredCleanup
import app.circlet.strap.link.restoredCleanup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LinkAttemptsTest {
    @Test
    fun aNewAttemptDisownsTheOneBefore() {
        val attempts = LinkAttempts()
        val first = attempts.begin()
        assertTrue(attempts.owns(first))
        val second = attempts.begin()
        assertFalse(attempts.owns(first))
        assertTrue(attempts.owns(second))
    }

    @Test
    fun endingAnAttemptLeavesNoOwner() {
        val attempts = LinkAttempts()
        val attempt = attempts.begin()
        attempts.end()
        assertFalse(attempts.owns(attempt))
        assertFalse(attempts.owns(null))
        assertTrue(attempts.owns(attempts.begin()))
    }

    @Test
    fun restoredLinksToAnUnpairedStrapAreCancelled() {
        val restored = listOf("AAAA-1", "BBBB-2")
        assertEquals(
            RestoredCleanup(cancel = listOf("BBBB-2"), stopScan = false),
            restoredCleanup(restored, restoredScan = false, paired = "aaaa-1", scanRequested = false),
        )
        assertEquals(restored, restoredCleanup(restored, false, paired = null, scanRequested = false).cancel)
    }

    @Test
    fun aRestoredScanStopsUnlessTheAppAskedForOne() {
        assertTrue(restoredCleanup(emptyList(), restoredScan = true, paired = null, scanRequested = false).stopScan)
        assertFalse(restoredCleanup(emptyList(), restoredScan = true, paired = null, scanRequested = true).stopScan)
        assertFalse(restoredCleanup(emptyList(), restoredScan = false, paired = null, scanRequested = false).stopScan)
    }
}

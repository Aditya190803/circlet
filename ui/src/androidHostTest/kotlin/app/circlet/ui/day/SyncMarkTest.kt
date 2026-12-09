package app.circlet.ui.day

import app.circlet.core.LinkState
import app.circlet.core.StrapState
import app.circlet.core.SyncOutcome
import app.circlet.core.SyncProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncMarkTest {
    private val connected = StrapState(link = LinkState.CONNECTED)

    @Test fun nothingWhenUnpairedOrIdle() {
        assertNull(syncMark(StrapState(link = LinkState.UNPAIRED), refreshing = true))
        assertNull(syncMark(connected, refreshing = false))
    }

    @Test fun syncingWhileDrainingRequestedOrReconnecting() {
        assertEquals(SyncMark.SYNCING, syncMark(connected.copy(sync = SyncProgress(10, draining = true)), false))
        assertEquals(SyncMark.SYNCING, syncMark(connected, refreshing = true))
        assertEquals(SyncMark.SYNCING, syncMark(StrapState(link = LinkState.RECONNECTING), false))
    }

    @Test fun failedWhenLastDrainBrokeOff() {
        val stalled = connected.copy(sync = SyncProgress(0, draining = false, lastOutcome = SyncOutcome.STALLED))
        assertEquals(SyncMark.FAILED, syncMark(stalled, false))
        val done = connected.copy(sync = SyncProgress(0, draining = false, lastOutcome = SyncOutcome.COMPLETED))
        assertNull(syncMark(done, false))
    }
}

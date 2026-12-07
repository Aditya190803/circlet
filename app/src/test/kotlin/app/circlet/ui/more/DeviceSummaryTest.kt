package app.circlet.ui.more

import app.circlet.core.LinkState
import app.circlet.core.StrapState
import app.circlet.ui.strap.Access
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceSummaryTest {
    private fun access(all: Boolean) = Access(all, all, all, {}, {}, {})

    @Test fun unpairedAsksToPair() {
        assertEquals("No strap paired. Tap to pair one.", deviceSummary(StrapState(), access(true)))
    }

    @Test fun pairedShowsNameStateAndBattery() {
        val strap = StrapState(link = LinkState.CONNECTED, name = "WHOOP 4C1", batteryPercent = 84.6)
        assertEquals("WHOOP 4C1 · Connected · 85%", deviceSummary(strap, access(true)))
    }

    @Test fun missingBackgroundAccessIsFlagged() {
        val strap = StrapState(link = LinkState.DISCONNECTED)
        assertEquals("Strap · Offline · background sync needs attention", deviceSummary(strap, access(false)))
    }
}

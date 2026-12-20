package app.circlet.ui.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BarScrubTest {
    @Test
    fun aTouchReadsTheBarUnderItAcrossAWeekAndAMonth() {
        assertEquals(0, heldBar(0f, 7))
        assertEquals(3, heldBar(0.5f, 7))
        assertEquals(6, heldBar(1f, 7))
        assertEquals(29, heldBar(0.999f, 30))
        assertEquals(15, heldBar(0.51f, 30))
        assertEquals(0, heldBar(-0.2f, 30))
        assertNull(heldBar(0.5f, 0))
    }

    @Test
    fun aHeldBarAlwaysSaysSomething() {
        assertEquals("72%", barReading(72f, "72%"))
        assertEquals("64", barReading(63.6f, ""))
        assertEquals("No reading", barReading(null, ""))
        assertEquals("No reading", barReading(null, "-"))
    }
}

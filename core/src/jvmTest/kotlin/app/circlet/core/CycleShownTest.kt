package app.circlet.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CycleShownTest {
    private val settings = UserSettings(MassUnit.KILOGRAM, ClockStyle.MATCH_SYSTEM, DoubleTapAction.STOP_ALARM, false)

    @Test
    fun followsTheProfileUntilTheUserChooses() {
        assertEquals(listOf(true, false, true), listOf(Sex.FEMALE, Sex.MALE, Sex.UNSPECIFIED).map(settings::showsCycle))
        assertEquals(true, settings.copy(cycleTracking = true).showsCycle(Sex.MALE))
        assertEquals(false, settings.copy(cycleTracking = false).showsCycle(Sex.FEMALE))
    }
}

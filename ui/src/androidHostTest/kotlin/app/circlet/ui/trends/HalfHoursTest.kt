package app.circlet.ui.trends

import app.circlet.core.MetricKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HalfHoursTest {
    @Test
    fun theBusiestStepSlotIsTheLargest() {
        val hours = HalfHours(700.0, listOf(null, 200.0, 500.0, 0.0))
        assertEquals(IndexedValue(2, 500.0), hours.busiest(MetricKind.STEPS))
    }

    @Test
    fun theBusiestStrainSlotIsTheLargestClimb() {
        val hours = HalfHours(9.0, listOf(1.0, 1.5, 8.0, 9.0))
        assertEquals(IndexedValue(2, 6.5), hours.busiest(MetricKind.STRAIN))
    }

    @Test
    fun aStillDayHasNoBusiestSlot() {
        assertNull(HalfHours(0.0, listOf(null, 0.0, 0.0)).busiest(MetricKind.STEPS))
    }
}

package app.circlet.ui.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScrubTest {
    private val morningOnly: List<Int?> = List(1440) { minute -> if (minute < 600) 60 + minute % 7 else null }

    @Test
    fun aTouchOnDataReadsItsOwnBucket() {
        assertEquals(300 until 305, scrubBucket(morningOnly, 300f / 1439))
    }

    @Test
    fun scrubbingPastTheLastSyncedMinuteHoldsTheLastReading() {
        assertEquals(595 until 600, scrubBucket(morningOnly, 0.9f))
        assertEquals(595 until 600, scrubBucket(morningOnly, 1f))
    }

    @Test
    fun aGapReadsTheNearestBucketWithData() {
        val gap: List<Int?> = List(60) { minute -> if (minute < 10 || minute >= 40) 70 else null }
        assertEquals(5 until 10, scrubBucket(gap, 15f / 59))
        assertEquals(40 until 45, scrubBucket(gap, 35f / 59))
    }

    @Test
    fun aDayWithNoReadingsReadsNothing() {
        assertNull(scrubBucket(List(1440) { null }, 0.5f))
        assertNull(scrubBucket(emptyList(), 0.5f))
    }

    @Test
    fun anEmptyHalfHourHoldsTheNearestOneWithAReading() {
        assertEquals(19, scrubSlot(setOf(4, 19), 0.9f, 48))
        assertEquals(4, scrubSlot(setOf(4, 19), 0f, 48))
        assertNull(scrubSlot(emptySet(), 0.5f, 48))
    }

    @Test
    fun aHalfHourReadsAsAClockRange() {
        assertEquals("9:30 AM to 10:00 AM", halfHourLabel(19, twentyFourHour = false))
        assertEquals("11:30 PM to 12:00 AM", halfHourLabel(47, twentyFourHour = false))
        assertEquals("23:30 to 00:00", halfHourLabel(47, twentyFourHour = true))
    }
}

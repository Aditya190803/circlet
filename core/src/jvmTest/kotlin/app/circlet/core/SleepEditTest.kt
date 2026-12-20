package app.circlet.core

import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepEditTest {
    private val now = Instant.parse("2026-06-15T12:00:00Z")

    @Test
    fun aSleepWindowNeedsAWakeAfterBedNotInTheFutureAndUnderADay() {
        val bed = now - 8.hours
        assertEquals("Wake time has to be after bed time.", rejectedSleepWindow(bed, bed, now))
        assertEquals("Wake time cannot be in the future.", rejectedSleepWindow(bed, now + 1.seconds, now))
        assertEquals(
            "Sleep has to be shorter than 24 hours.",
            rejectedSleepWindow(now - 24.hours, now, now),
        )
        assertNull(rejectedSleepWindow(now - 24.hours + 1.seconds, now, now))
        assertNull(rejectedSleepWindow(bed, now, now))
    }

    @Test
    fun anEditIsEmptyOnlyWhenItChangesNothing() {
        val bed = now - 3600.seconds
        assertTrue(SleepEdit().isEmpty)
        assertFalse(SleepEdit(deleted = true).isEmpty)
        assertFalse(SleepEdit(rejectedNaps = setOf(bed)).isEmpty)
        assertEquals(bed to now, SleepEdit(start = bed, end = now).window)
        assertNull(SleepEdit(start = bed).window)
        assertNull(SleepEdit(start = bed, end = now, deleted = true).window)
    }

    @Test
    fun anAddedNapMakesTheEditNonEmpty() {
        assertFalse(SleepEdit(addedNaps = listOf(AddedNap(now - 1.hours, now))).isEmpty)
    }

    @Test
    fun aNapNeedsAnEndAfterItsStartNotInTheFutureAtMostFourHoursAndNoOverlap() {
        val start = now - 1.hours
        assertEquals("The nap has to end after it starts.", rejectedNap(start, start, now))
        assertEquals("The nap cannot end in the future.", rejectedNap(start, now + 1.seconds, now))
        assertEquals(
            "A nap can be at most 4 hours. Log a longer sleep as the night.",
            rejectedNap(now - 4.hours - 1.seconds, now, now),
        )
        assertNull(rejectedNap(now - 4.hours, now, now))
        val earlier = AddedNap(now - 3.hours, now - 2.hours)
        assertEquals("This overlaps a nap you already added.", rejectedNap(now - 150.minutes, now - 1.hours, now, listOf(earlier)))
        assertNull(rejectedNap(now - 2.hours, now - 1.hours, now, listOf(earlier)))
    }

    @Test
    fun anEditIsCheckedWindowFirstThenEachNapAgainstTheOnesBeforeIt() {
        val nap = AddedNap(now - 2.hours, now - 1.hours)
        assertNull(rejectedSleepEdit(SleepEdit(start = now - 10.hours, end = now - 3.hours, addedNaps = listOf(nap)), now))
        assertEquals(
            "Wake time has to be after bed time.",
            rejectedSleepEdit(SleepEdit(start = now, end = now - 1.hours, addedNaps = listOf(nap)), now),
        )
        assertEquals(
            "This overlaps a nap you already added.",
            rejectedSleepEdit(SleepEdit(addedNaps = listOf(nap, nap)), now),
        )
        assertNull(rejectedSleepEdit(SleepEdit(start = now, end = now - 1.hours, deleted = true), now))
    }

    @Test
    fun aNapCannotOverlapTheNight() {
        val night = now - 10.hours to now - 3.hours
        assertEquals("This overlaps the night’s sleep.", rejectedNap(now - 4.hours, now - 2.hours, now, night = night))
        assertNull(rejectedNap(now - 3.hours, now - 2.hours, now, night = night))
        assertEquals(
            "This overlaps the night’s sleep.",
            rejectedSleepEdit(SleepEdit(start = night.first, end = night.second, addedNaps = listOf(AddedNap(now - 4.hours, now - 2.hours))), now),
        )
    }
}

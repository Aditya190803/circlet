package app.circlet.ui.day

import app.circlet.core.ADDED_NAP_ID_PREFIX
import app.circlet.core.AbsentReason
import app.circlet.core.AddedNap
import app.circlet.core.Metric
import app.circlet.core.SleepEdit
import app.circlet.core.SleepKind
import app.circlet.core.SleepSession
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepEditLogicTest {
    private val zone = TimeZone.UTC
    private val date = LocalDate(2026, 6, 15)

    @Test
    fun anAddedNightStartsAtElevenToSevenOnceMorningHasPassed() {
        val now = Instant.parse("2026-06-15T12:00:30Z")
        val (bed, wake) = suggestedSleepWindow(date, zone, now, null)
        assertEquals(Instant.parse("2026-06-14T23:00:00Z"), bed)
        assertEquals(Instant.parse("2026-06-15T07:00:00Z"), wake)
    }

    @Test
    fun anAddedNightIsPulledBackWhenSevenHasNotHappenedYet() {
        val now = Instant.parse("2026-06-15T05:10:45Z")
        val (bed, wake) = suggestedSleepWindow(date, zone, now, null)
        assertEquals(Instant.parse("2026-06-15T05:10:00Z"), wake)
        assertEquals(Instant.parse("2026-06-14T21:10:00Z"), bed)
    }

    @Test
    fun rejectingAndKeepingANapTogglesItsStart() {
        val nap = Instant.parse("2026-06-15T13:00:00Z")
        val rejected = null.withNap(nap, counted = false)
        assertEquals(setOf(nap), rejected.rejectedNaps)
        assertTrue(rejected.withNap(nap, counted = true).isEmpty)
    }

    @Test
    fun mainSleepEditsKeepTheNapChoices() {
        val nap = Instant.parse("2026-06-15T13:00:00Z")
        val base = SleepEdit(rejectedNaps = setOf(nap))
        val start = Instant.parse("2026-06-15T01:00:00Z")
        val end = Instant.parse("2026-06-15T08:00:00Z")
        val window = base.withWindow(start, end)
        assertEquals(start to end, window.window)
        assertEquals(setOf(nap), window.rejectedNaps)
        assertTrue(window.changesMain)
        val removed = window.withMainRemoved()
        assertTrue(removed.deleted)
        assertEquals(null, removed.window)
        val detected = removed.withDetectedMain()
        assertFalse(detected.changesMain)
        assertEquals(setOf(nap), detected.rejectedNaps)
        assertFalse(null.changesMain)
    }

    @Test
    fun aRejectedNapIsListedOnceEvenBeforeTheDayIsScoredAgain() {
        val nap = session("nap-2026-06-15-0", Instant.parse("2026-06-15T13:00:00Z"), 40.minutes)
        val other = session("nap-2026-06-15-1", Instant.parse("2026-06-15T17:00:00Z"), 20.minutes)
        val edit = null.withNap(nap.start, counted = false)

        val stale = napRows(listOf(nap, other), edit)
        assertEquals(listOf(other), stale.detected)
        assertEquals(listOf(nap.start), stale.rejected)

        val rescored = napRows(listOf(other), edit)
        assertEquals(stale, rescored)
    }

    @Test
    fun anAddedNapIsListedFromTheEditAndHidesTheDetectedNapItOverlaps() {
        val detected = session("nap-2026-06-15-0", Instant.parse("2026-06-15T13:00:00Z"), 40.minutes)
        val added = AddedNap(Instant.parse("2026-06-15T13:10:00Z"), Instant.parse("2026-06-15T13:50:00Z"))
        val edit = null.withAddedNap(added)

        val rows = napRows(listOf(detected), edit)
        assertTrue(rows.detected.isEmpty())
        assertEquals(listOf(added), rows.added)

        val scored = session("${ADDED_NAP_ID_PREFIX}2026-06-15-0", added.start, 40.minutes)
        val removed = edit.withoutAddedNap(added)
        assertTrue(removed.isEmpty)
        val afterRemove = napRows(listOf(scored), removed)
        assertTrue(afterRemove.isEmpty)
    }

    @Test
    fun addedNapsStayInTimeOrderAndKeepTheOtherChoices() {
        val reject = Instant.parse("2026-06-15T09:00:00Z")
        val late = AddedNap(Instant.parse("2026-06-15T16:00:00Z"), Instant.parse("2026-06-15T16:20:00Z"))
        val early = AddedNap(Instant.parse("2026-06-15T11:00:00Z"), Instant.parse("2026-06-15T11:30:00Z"))
        val edit = null.withNap(reject, counted = false).withAddedNap(late).withAddedNap(early)
        assertEquals(listOf(early, late), edit.addedNaps)
        assertEquals(setOf(reject), edit.rejectedNaps)
        assertEquals(listOf(early, late), edit.withWindow(Instant.parse("2026-06-15T00:00:00Z"), Instant.parse("2026-06-15T07:00:00Z")).addedNaps)
    }

    @Test
    fun anAddedNapStartsAtTwoUnlessThatIsStillAhead() {
        val afternoon = suggestedNapWindow(date, zone, Instant.parse("2026-06-15T18:00:00Z"))
        assertEquals(Instant.parse("2026-06-15T14:00:00Z") to Instant.parse("2026-06-15T14:30:00Z"), afternoon)
        val morning = suggestedNapWindow(date, zone, Instant.parse("2026-06-15T10:12:40Z"))
        assertEquals(Instant.parse("2026-06-15T09:42:00Z") to Instant.parse("2026-06-15T10:12:00Z"), morning)
    }

    private fun session(id: String, start: Instant, length: Duration) = SleepSession(
        id = id,
        kind = SleepKind.NAP,
        start = start,
        end = start + length,
        epochs = emptyList(),
        cycles = emptyList(),
        latency = Duration.ZERO,
        efficiency = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
        wakeEvents = emptyList(),
        timeInBed = length,
        timeAsleep = length,
    )
}

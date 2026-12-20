package app.circlet.ui.day

import app.circlet.core.AbsentReason
import app.circlet.core.emptyDay
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EditSpanTest {
    private val zone = TimeZone.UTC
    private val date = LocalDate(2026, 6, 15)
    private val now = Instant.parse("2026-06-15T20:00:00Z")
    private fun at(text: String) = Instant.parse(text)

    @Test
    fun theNightRunsFromSixInTheEveningToTwoInTheAfternoonAndWidensForALateWake() {
        val usual = nightSpan(date, zone, now, at("2026-06-14T23:00:00Z") to at("2026-06-15T07:00:00Z"))
        assertEquals(EditSpan(at("2026-06-14T18:00:00Z"), at("2026-06-15T14:00:00Z"), at("2026-06-15T14:00:00Z")), usual)
        val late = nightSpan(date, zone, now, at("2026-06-15T04:00:00Z") to at("2026-06-15T15:30:00Z"))
        assertEquals(at("2026-06-15T16:30:00Z"), late.end)
        val early = nightSpan(date, zone, at("2026-06-15T05:00:00Z"), at("2026-06-14T23:00:00Z") to at("2026-06-15T04:55:00Z"))
        assertEquals(at("2026-06-15T05:00:00Z"), early.latest)
    }

    @Test
    fun aHandleSnapsToFiveMinutesAndStaysInsideTheSpanAndApartFromTheOther() {
        val span = napSpan(date, zone, now, at("2026-06-15T14:00:00Z") to at("2026-06-15T14:30:00Z"))
        val window = at("2026-06-15T14:00:00Z") to at("2026-06-15T14:30:00Z")
        assertEquals(at("2026-06-15T13:35:00Z") to window.second, moveHandle(span, window, Handle.START, at("2026-06-15T13:33:10Z")))
        assertEquals(at("2026-06-15T14:20:00Z") to window.second, moveHandle(span, window, Handle.START, at("2026-06-15T14:29:00Z")))
        assertEquals(span.start to window.second, moveHandle(span, window, Handle.START, at("2026-06-15T02:00:00Z")))
        assertEquals(window.first to now, moveHandle(span, window, Handle.END, at("2026-06-15T21:40:00Z")))
        assertEquals(window.first to at("2026-06-15T14:31:00Z"), moveHandle(span, window, Handle.END, window.second + 1.minutes, 1.minutes))
    }

    @Test
    fun aWindowShorterThanTheMinimumIsWidenedWhenAHandleMoves() {
        val window = at("2026-06-15T08:02:00Z") to at("2026-06-15T08:07:00Z")
        val span = napSpan(date, zone, now, window)
        assertEquals(at("2026-06-15T08:00:00Z") to at("2026-06-15T08:10:00Z"), moveHandle(span, window, Handle.START, at("2026-06-15T08:00:00Z")))
        assertEquals(window.first to at("2026-06-15T08:12:00Z"), moveHandle(span, window, Handle.END, at("2026-06-15T08:05:00Z")))
        val late = EditSpan(at("2026-06-15T08:00:00Z"), at("2026-06-15T22:00:00Z"), now)
        assertEquals(now - 10.minutes to now, moveHandle(late, now - 3.minutes to now, Handle.START, now))
        val cramped = EditSpan(at("2026-06-15T08:00:00Z"), at("2026-06-15T08:05:00Z"), at("2026-06-15T08:05:00Z"))
        val short = at("2026-06-15T08:02:00Z") to at("2026-06-15T08:04:00Z")
        assertEquals(short, moveHandle(cramped, short, Handle.START, at("2026-06-15T08:00:00Z")))
        assertEquals(short, moveHandle(cramped, short, Handle.END, at("2026-06-15T08:05:00Z")))
    }

    @Test
    fun aTimeSnapsToTheNearestStep() {
        assertEquals(at("2026-06-15T08:05:00Z"), snapped(at("2026-06-15T08:07:29Z")))
        assertEquals(at("2026-06-15T08:10:00Z"), snapped(at("2026-06-15T08:07:31Z")))
        assertEquals(at("2026-06-15T08:07:00Z"), snapped(at("2026-06-15T08:07:20Z"), 1.minutes))
    }

    @Test
    fun aHandleTouchesItsLimitAtTheEdgeAndPastIt() {
        val window = at("2026-06-15T14:00:00Z") to at("2026-06-15T14:30:00Z")
        val span = napSpan(date, zone, now, window)
        fun startAt(to: Instant) = moveHandle(span, window, Handle.START, to).first
        assertEquals(false, touchesLimit(span, window, Handle.START, startAt(span.start + 5.minutes)))
        assertEquals(true, touchesLimit(span, window, Handle.START, startAt(window.second)))
        assertEquals(true, touchesLimit(span, window, Handle.START, startAt(span.start)))
        assertEquals(true, touchesLimit(span, window, Handle.START, startAt(span.reach(-0.01f))))
        assertEquals(true, touchesLimit(span, window, Handle.START, startAt(span.start - 1.minutes)))
        fun endAt(to: Instant) = moveHandle(span, window, Handle.END, to).second
        assertEquals(true, touchesLimit(span, window, Handle.END, endAt(now + 2.minutes)))
        assertEquals(false, touchesLimit(span, window, Handle.END, endAt(now - 5.minutes)))
        assertEquals(true, touchesLimit(span, window, Handle.END, endAt(window.first)))
        assertEquals(false, touchesLimit(span, window, Handle.END, endAt(window.first + 15.minutes)))
        assertEquals(true, touchesLimit(span, window, Handle.END, endAt(span.start)))
    }

    @Test
    fun theNearerHandleTakesATouch() {
        val span = EditSpan(at("2026-06-15T00:00:00Z"), at("2026-06-15T10:00:00Z"), at("2026-06-15T10:00:00Z"))
        val window = at("2026-06-15T02:00:00Z") to at("2026-06-15T08:00:00Z")
        assertEquals(Handle.START, nearerHandle(span, window, 0.1f))
        assertEquals(Handle.START, nearerHandle(span, window, 0.45f))
        assertEquals(Handle.END, nearerHandle(span, window, 0.6f))
        assertEquals(at("2026-06-15T05:00:00Z"), span.at(0.5f))
        assertEquals(0.2f, span.fraction(window.first), 1e-6f)
        assertEquals(at("2026-06-15T11:00:00Z"), snapped(span.reach(1.1f)))
        assertEquals(span.end, span.at(1.1f))
    }

    @Test
    fun heartRateComesFromTheDayEachMinuteFallsOn() {
        val evening = emptyDay(LocalDate(2026, 6, 14), AbsentReason.NOT_ENOUGH_DATA).copy(heartRateByMinute = List(1440) { if (it == 1439) 61 else null })
        val morning = emptyDay(date, AbsentReason.NOT_ENOUGH_DATA).copy(heartRateByMinute = List(1440) { if (it == 0) 58 else null })
        val span = EditSpan(at("2026-06-14T23:58:00Z"), at("2026-06-15T00:02:00Z"), now)
        assertEquals(listOf(null, 61, 58, null), heartRateAcross(span, zone, listOf(evening, morning)))
        assertNull(heartRateAcross(span, zone, emptyList())[1])
    }
}

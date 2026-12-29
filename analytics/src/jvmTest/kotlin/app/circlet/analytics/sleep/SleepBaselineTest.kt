package app.circlet.analytics.sleep

import app.circlet.core.AbsentReason
import app.circlet.core.Confidence
import app.circlet.core.DaySummary
import app.circlet.core.Metric
import app.circlet.core.Profile
import app.circlet.core.Sex
import app.circlet.core.SleepKind
import app.circlet.core.SleepSession
import app.circlet.core.emptyDay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Test

class SleepBaselineTest {
    private val zone = TimeZone.UTC
    private val today = LocalDate(2026, 6, 15)

    private fun emptySegments() = SleepSegments(
        series = AlignedSeries(emptyList(), emptyList(), emptyList(), emptyList(), worn = false),
        main = Metric.absent(AbsentReason.NO_SLEEP),
        naps = emptyList(),
    )

    private fun historyWith(hoursSlept: Double, nights: Int = 21): List<DaySummary> = (nights downTo 1).map { ago ->
        val day = today.minus(ago, DateTimeUnit.DAY)
        val start = day.minus(1, DateTimeUnit.DAY).atTime(23, 0).toInstant(zone)
        val dur = hoursSlept.hours
        val session = SleepSession(
            id = "main-$day",
            kind = SleepKind.MAIN,
            start = start,
            end = start + dur,
            epochs = emptyList(),
            cycles = emptyList(),
            latency = Duration.ZERO,
            efficiency = Metric.of(90, Confidence.MEDIUM),
            wakeEvents = emptyList(),
            timeInBed = dur,
            timeAsleep = dur,
        )
        emptyDay(day, AbsentReason.NOT_ENOUGH_DATA).copy(sleep = Metric.of(session, Confidence.MEDIUM))
    }

    @Test
    fun shortWeekendSleepNeverDropsBaselineBelowAgeEstimate() {
        val adult = Profile(null, 30, Sex.MALE, 175.0, 70.0, null, emptyList())
        val shortHistory = historyWith(6.5)
        val adultSleep = finishSleep(emptySegments(), shortHistory, zone, today, adult)
        assertEquals(8.hours, adultSleep.need.breakdown!!.baseline.value)

        val teen = Profile(null, 16, Sex.FEMALE, 165.0, 55.0, null, emptyList())
        val teenSleep = finishSleep(emptySegments(), historyWith(8.2), zone, today, teen)
        assertEquals(9.hours, teenSleep.need.breakdown!!.baseline.value)
    }

    @Test
    fun longerPersonalWeekendSleepStillRaisesBaselineUpToCap() {
        val adult = Profile(null, 30, Sex.MALE, 175.0, 70.0, null, emptyList())
        val longSleep = finishSleep(emptySegments(), historyWith(9.0), zone, today, adult)
        assertEquals(9.hours, longSleep.need.breakdown!!.baseline.value)

        val cappedSleep = finishSleep(emptySegments(), historyWith(10.5), zone, today, adult)
        assertEquals(9.5.hours, cappedSleep.need.breakdown!!.baseline.value)
    }
}

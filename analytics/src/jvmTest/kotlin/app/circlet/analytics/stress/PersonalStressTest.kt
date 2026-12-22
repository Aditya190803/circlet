package app.circlet.analytics.stress

import app.circlet.core.AbsentReason
import app.circlet.core.Confidence
import app.circlet.core.DaySummary
import app.circlet.core.Hrv
import app.circlet.core.Metric
import app.circlet.core.Profile
import app.circlet.core.RestingHeartRate
import app.circlet.core.Sample
import app.circlet.core.Sex
import app.circlet.core.emptyDay
import kotlin.math.ln
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalStressTest {
    private val date = LocalDate(2026, 12, 7)
    private val zone = TimeZone.UTC
    private val profile = Profile(LocalDate(1996, 6, 1), null, Sex.MALE, 180.0, 78.0, 190, emptyList())

    private fun night(daysBack: Int, rmssd: Double = 60.0, resting: Int = 55): DaySummary {
        val day = emptyDay(date.minus(daysBack, DateTimeUnit.DAY), AbsentReason.NOT_ENOUGH_DATA)
        return day.copy(
            heart = day.heart.copy(
                resting = RestingHeartRate(Metric.of(resting, Confidence.HIGH)),
                hrv = Hrv(Metric.of(rmssd, Confidence.HIGH), Metric.absent(AbsentReason.NOT_ENOUGH_DATA), null),
            ),
        )
    }

    private val history = (1..14).map { night(it) }

    @Test fun needsFourNightsOfBaseline() {
        assertNull(stressBaseline(history.take(3), date, profile))
        val base = stressBaseline(history.take(4), date, profile)!!
        assertEquals(ln(60.0), base.lnRmssd, 1e-9)
        assertEquals(55.0, base.restingBpm, 1e-9)
        assertEquals(55.0 + 0.45 * (190 - 55), base.exerciseFloorBpm, 1e-9)
    }

    @Test fun nightsOlderThanTwoWeeksDoNotCount() {
        val old = (15..30).map { night(it) }
        assertNull(stressBaseline(old, date, profile))
    }

    @Test fun aRelaxedReadingIsLowAndAnArousedOneIsHigh() {
        val base = stressBaseline(history, date, profile)!!
        val relaxed = personalStressScore(StressReading(0, 55.0 + 13.5, 45.0), base)
        val aroused = personalStressScore(StressReading(0, 55.0 + 54.0, 15.0), base)
        assertEquals(0.7, relaxed / 100 * 3, 0.05)
        assertTrue(relaxed < 34.0)
        assertTrue(aroused >= 67.0)
    }

    @Test fun walkingAboutIsNotStressButTheSameReadingSittingStillIs() {
        val base = stressBaseline(history, date, profile)!!
        fun onThree(motionG: Double) = personalStressScore(StressReading(0, 95.0, 24.0, motionG), base) / 100 * 3
        assertTrue("still ${onThree(0.04)}", onThree(0.04) > 1.4)
        assertTrue("walking ${onThree(0.27)}", onThree(0.27) < 1.0)
        assertEquals(onThree(0.0), onThree(0.09), 1e-9)
    }

    @Test fun motionIsAveragedOverNeighbouringSecondsOnly() {
        fun at(second: Long, x: Float) = Sample(second, 70, emptyList(), app.circlet.core.GravityVector(x, 0f, 1f), null, null)
        val shaking = (0L until 60L).map { at(it, if (it % 2 == 0L) 0f else 0.2f) }
        assertEquals(0.2, motionByWindow(shaking).getValue(300_000L), 1e-6)
        assertTrue(motionByWindow(shaking.filter { it.epochSecond % 2 == 0L }).isEmpty())
        assertTrue(motionByWindow(shaking.take(10)).isEmpty())
    }

    @Test fun readingsAreFiveMinuteWindowsWithCleanRmssd() {
        val (nn, times) = beats(start = 0.0, minutes = 10, meanMs = 1000.0, jitterMs = 40.0)
        val readings = stressReadings(nn, times)
        assertEquals(2, readings.size)
        assertEquals(60.0, readings[0].meanBpm, 0.5)
        assertEquals(40.0, readings[0].rmssdMs, 1.0)
    }

    @Test fun dayStressUsesTheBaselineAndLeavesOutExercise() {
        val dayStart = date.atStartOfDayIn(zone).epochSeconds
        val calm = samples(dayStart + 3_600, minutes = 30, meanMs = 1000.0, jitterMs = 120.0)
        val workout = samples(dayStart + 7_200, minutes = 30, meanMs = 400.0, jitterMs = 4.0)
        val now = Instant.fromEpochSeconds(dayStart + 86_000)
        val personal = dayStress(calm + workout, zone, date, now, history, profile)
        assertTrue(personal.timeline.size in 5..6)
        assertTrue(personal.timeline.all { it.score < 34.0 })
        val fallback = dayStress(calm + workout, zone, date, now)
        assertTrue(fallback.timeline.size > personal.timeline.size)
    }

    private fun beats(start: Double, minutes: Int, meanMs: Double, jitterMs: Double): Pair<List<Double>, List<Double>> {
        val nn = ArrayList<Double>()
        val times = ArrayList<Double>()
        var t = start
        var k = 0
        while (t < start + minutes * 60_000.0) {
            val rr = meanMs + if (k++ % 2 == 0) jitterMs / 2 else -jitterMs / 2
            t += rr
            nn += rr
            times += t
        }
        return nn to times
    }

    /** One sample a second carrying the beats that fall in it. */
    private fun samples(fromSecond: Long, minutes: Int, meanMs: Double, jitterMs: Double): List<Sample> {
        val (nn, times) = beats(fromSecond * 1000.0, minutes, meanMs, jitterMs)
        val bySecond = nn.indices.groupBy { ((times[it] - nn[it]) / 1000).toLong() }
        return (fromSecond until fromSecond + minutes * 60L).map { second ->
            val rr = bySecond[second].orEmpty().map { nn[it].toInt() }
            Sample(second, (60_000 / meanMs).toInt(), rr, null, null, null)
        }
    }
}

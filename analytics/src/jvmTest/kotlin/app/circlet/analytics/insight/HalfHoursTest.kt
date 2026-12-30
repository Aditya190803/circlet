package app.circlet.analytics.insight

import app.circlet.core.AbsentReason
import app.circlet.core.Confidence
import app.circlet.core.DaySummary
import app.circlet.core.Metric
import app.circlet.core.MetricKind
import app.circlet.core.Profile
import app.circlet.core.RestingHeartRate
import app.circlet.core.Sex
import app.circlet.core.StepReading
import app.circlet.core.Steps
import app.circlet.core.StressPoint
import app.circlet.core.emptyDay
import kotlin.time.Duration.Companion.minutes
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HalfHoursTest {
    private val date = LocalDate(2026, 10, 13)
    private val zone = TimeZone.of("Asia/Kolkata")
    private val midnight = date.atStartOfDayIn(zone)
    private val profile = Profile(null, 35, Sex.MALE, 180.0, 80.0, null, emptyList())

    private fun at(minute: Int, count: Long) = StepReading((midnight + minute.minutes).toEpochMilliseconds(), count)

    private fun day(change: DaySummary.() -> DaySummary) = emptyDay(date, AbsentReason.NOT_ENOUGH_DATA).change()

    private fun split(metric: MetricKind, day: DaySummary, steps: List<StepReading> = emptyList()) =
        CircletInsight().halfHours(metric, day, emptyList(), profile, steps, zone)

    /** At 65 except for an hour at 140 from 10:00, worn until minute [until]. */
    private fun worn(until: Int) = day {
        copy(
            heart = heart.copy(resting = RestingHeartRate(Metric.of(55, Confidence.HIGH))),
            heartRateByMinute = List(1440) { m -> if (m >= until) null else if (m in 600 until 660) 140 else 65 },
        )
    }

    @Test
    fun stepsLandInTheirLocalHalfHourAndAddUpToTheDay() {
        val readings = listOf(at(-20, 0), at(-10, 100), at(545, 100), at(549, 600), at(575, 600), at(579, 901))
        val slots = split(MetricKind.STEPS, day { copy(steps = Steps(Metric.of(801, Confidence.MEDIUM))) }, readings)
        assertEquals(500.0, slots[18]!!, 0.0)
        assertEquals(301.0, slots[19]!!, 0.0)
        assertEquals(801.0, slots.filterNotNull().sum(), 0.0)
        assertNull(slots[20])
    }

    @Test
    fun stepsNeverPassTheStoredDayCount() {
        val readings = listOf(at(0, 0), at(5, 100), at(70, 100), at(75, 400))
        val slots = split(MetricKind.STEPS, day { copy(steps = Steps(Metric.of(100, Confidence.MEDIUM))) }, readings)
        assertEquals(100.0, slots.filterNotNull().sum(), 0.0)
    }

    @Test
    fun aDayWithoutAStepCountHasNoSlots() {
        assertTrue(split(MetricKind.STEPS, day { this }, listOf(at(0, 0), at(5, 100))).all { it == null })
    }

    @Test
    fun caloriesStopWhereTheDaysTotalStops() {
        // Mifflin-St Jeor for this profile is 1,755 kcal a day: 36.6 in each resting half hour.
        val slots = split(MetricKind.CALORIES, worn(until = 720).copy(calories = Metric.of(600, Confidence.MEDIUM)))
        assertEquals(36.6, slots[0]!!, 1.0)
        assertEquals(600.0, slots.filterNotNull().sum(), 0.0)
        assertNull(slots[23])
    }

    @Test
    fun strainClimbsThroughTheWorkoutAndEndsOnTheDayScore() {
        val slots = split(
            MetricKind.STRAIN,
            worn(until = 720).let { it.copy(strain = it.strain.copy(score = Metric.of(11.4, Confidence.MEDIUM))) },
        )
        assertTrue(slots[19]!! < slots[20]!! && slots[20]!! < slots[21]!!)
        assertEquals(11.4, slots[23]!!, 1e-9)
        assertNull(slots[24])
    }

    @Test
    fun strainChartSurvivesActiveMinutesRoundedJustBelowTheCutoff() {
        // Resting 55, maxHr 196 -> cutoff = 55 + 0.3903 * 141 = 110.0323 bpm.
        // Minutes averaging 110.2 bpm round to 110 in heartRateByMinute, below the cutoff.
        val borderlineProfile = profile.copy(maxHeartRateBpm = 196)
        val day = day {
            copy(
                heart = heart.copy(resting = RestingHeartRate(Metric.of(55, Confidence.HIGH))),
                heartRateByMinute = List(1440) { m -> if (m >= 720) null else if (m in 600 until 660) 110 else 65 },
                strain = strain.copy(score = Metric.of(3.2, Confidence.MEDIUM)),
            )
        }
        val slots = CircletInsight().halfHours(MetricKind.STRAIN, day, emptyList(), borderlineProfile, emptyList(), zone)
        assertEquals(0.0, slots[19]!!, 1e-9)
        assertTrue("slot20=${slots[20]} slot21=${slots[21]}", slots[20]!! > 0.0 && slots[21]!! > slots[20]!!)
        assertEquals(3.2, slots[23]!!, 1e-9)
        assertNull(slots[24])

        // Truly resting minutes stay absent even with the +0.5 bpm fallback if score > 0.
        val allQuiet = day.copy(heartRateByMinute = List(1440) { m -> if (m >= 720) null else 65 })
        val quietSlots = CircletInsight().halfHours(MetricKind.STRAIN, allQuiet, emptyList(), borderlineProfile, emptyList(), zone)
        assertTrue(quietSlots.all { it == null })
    }

    @Test
    fun stressIsAveragedInsideTheHalfHour() {
        val points = listOf(60 to 20.0, 85 to 40.0, 90 to 90.0).map { (m, score) -> StressPoint(midnight + m.minutes, score) }
        val slots = split(MetricKind.STRESS, day { copy(stress = stress.copy(timeline = points)) })
        assertEquals(30.0, slots[2]!!, 1e-9)
        assertEquals(90.0, slots[3]!!, 1e-9)
        assertNull(slots[4])
    }
}

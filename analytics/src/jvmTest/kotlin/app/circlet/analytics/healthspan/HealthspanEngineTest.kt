package app.circlet.analytics.healthspan

import app.circlet.core.AbsentReason
import app.circlet.core.Activity
import app.circlet.core.ActivitySource
import app.circlet.core.Confidence
import app.circlet.core.DaySummary
import app.circlet.core.HEALTHSPAN_LOOKBACK_DAYS
import app.circlet.core.HealthspanFactor
import app.circlet.core.Metric
import app.circlet.core.Profile
import app.circlet.core.RestingHeartRate
import app.circlet.core.Sex
import app.circlet.core.SleepConsistency
import app.circlet.core.SleepKind
import app.circlet.core.SleepSession
import app.circlet.core.Sport
import app.circlet.core.Steps
import app.circlet.core.Vo2Max
import app.circlet.core.ZoneMinutes
import app.circlet.core.emptyDay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthspanEngineTest {
    private val today = LocalDate(2026, 12, 7)

    /** One member's six-month means and the years WHOOP showed for each (male, 23). */
    @Test fun curvesMatchWhatWhoopShowedOneMember() {
        fun years(factor: HealthspanFactor, value: Double) = HealthspanCurves.years(factor, value, 23.1, Sex.MALE)!!
        assertEquals(0.1, years(HealthspanFactor.SLEEP_CONSISTENCY, 69.0), 0.1)
        assertEquals(1.1, years(HealthspanFactor.HOURS_OF_SLEEP, 5.95), 0.15)
        assertEquals(-2.1, years(HealthspanFactor.ZONES_1_3, 346.0), 0.1)
        assertEquals(0.1, years(HealthspanFactor.ZONES_4_5, 9.0), 0.1)
        assertEquals(1.1, years(HealthspanFactor.STRENGTH, 11.0), 0.1)
        assertEquals(-0.5, years(HealthspanFactor.STEPS, 10_705.0), 0.1)
        assertEquals(-0.3, years(HealthspanFactor.VO2_MAX, 48.0), 0.1)
        assertEquals(0.7, years(HealthspanFactor.RESTING_HEART_RATE, 66.0), 0.1)
        assertEquals(0.6, years(HealthspanFactor.LEAN_BODY_MASS, 73.4), 0.15)
    }

    @Test fun enteredLeanMassCountsInBothWindows() {
        val days = (1..60).map { day(today.minus(it, DateTimeUnit.DAY), Habit()) }
        val result = HealthspanEngine.compute(days, profile().copy(leanMassPercent = 70.0), today)
        val lean = result.contributors.first { it.factor == HealthspanFactor.LEAN_BODY_MASS }
        assertEquals(70.0, lean.sixMonth!!, 1e-9)
        assertEquals(70.0, lean.thirtyDay!!, 1e-9)
        assertEquals(result.chronologicalAge!! + lean.years!!, result.age!!, 0.05)
        assertEquals(1.0, result.pace!!, 0.05)
    }

    @Test fun lookbackCoversTheOldestHistoryWeek() {
        assertEquals(HEALTHSPAN_LOOKBACK_DAYS, HealthspanEngine.SIX_MONTHS + HealthspanEngine.HISTORY_WEEKS * 7)
    }

    @Test fun targetsFollowThePaper() {
        assertEquals(44.0, HealthspanCurves.target(HealthspanFactor.VO2_MAX, 30.0, Sex.MALE)!!, 1e-9)
        assertEquals(38.0, HealthspanCurves.target(HealthspanFactor.VO2_MAX, 30.0, Sex.FEMALE)!!, 1e-9)
        assertEquals(5_600.0, HealthspanCurves.target(HealthspanFactor.STEPS, 65.0, Sex.MALE)!!, 1e-9)
        assertEquals(70.0, HealthspanCurves.target(HealthspanFactor.ZONES_1_3, 85.0, Sex.MALE)!!, 1e-9)
        for (factor in HealthspanFactor.entries) {
            val target = HealthspanCurves.target(factor, 30.0, Sex.FEMALE) ?: continue
            assertEquals("$factor at its target adds nothing", 0.0, HealthspanCurves.years(factor, target, 30.0, Sex.FEMALE)!!, 1e-9)
        }
    }

    @Test fun meetingEveryTargetKeepsTheCalendarAge() {
        val days = (1..200).map { day(today.minus(it, DateTimeUnit.DAY), Habit()) }
        val result = HealthspanEngine.compute(days, profile(), today)
        assertEquals(result.chronologicalAge!!, result.age!!, 0.05)
        assertEquals(1.0, result.pace!!, 0.05)
        assertTrue(!result.calibrating)
        assertEquals(12, result.history.size)
    }

    @Test fun shortSleepAndNoExerciseMakeTheAgeOlder() {
        val days = (1..200).map { day(today.minus(it, DateTimeUnit.DAY), Habit(sleepHours = 6.0, zone13 = 0, zone45 = 0, strength = 0, steps = 5_000)) }
        val result = HealthspanEngine.compute(days, profile(), today)
        assertTrue(result.age!! - result.chronologicalAge!! > 4.0)
    }

    @Test fun aBetterLastMonthSlowsThePace() {
        val days = (1..200).map { back ->
            val habit = if (back <= 30) Habit(steps = 12_000, zone13 = 40) else Habit(steps = 6_000, zone13 = 5)
            day(today.minus(back, DateTimeUnit.DAY), habit)
        }
        assertTrue(HealthspanEngine.compute(days, profile(), today).pace!! < 0.0)
    }

    @Test fun noAgeUntilThreeWeeksOfData() {
        val days = (1..20).map { day(today.minus(it, DateTimeUnit.DAY), Habit()) }
        val result = HealthspanEngine.compute(days, profile(), today)
        assertNull(result.age)
        assertEquals(AbsentReason.CALIBRATING, result.absentReason)
        assertEquals(20, result.trackedDays)
        assertNotNull(HealthspanEngine.compute(days + day(today.minus(21, DateTimeUnit.DAY), Habit()), profile(), today).age)
    }

    @Test fun noAgeWithoutABirthDateOrUnderEighteen() {
        val days = (1..60).map { day(today.minus(it, DateTimeUnit.DAY), Habit()) }
        assertNull(HealthspanEngine.compute(days, profile().copy(birthDate = null), today).age)
        assertNull(HealthspanEngine.compute(days, profile().copy(birthDate = today.minus(16, DateTimeUnit.YEAR)), today).age)
    }

    @Test fun todayIsLeftOutAndLeanMassStaysEmpty() {
        val days = (0..60).map { back -> day(today.minus(back, DateTimeUnit.DAY), if (back == 0) Habit(steps = 50_000) else Habit()) }
        val result = HealthspanEngine.compute(days, profile(), today)
        val steps = result.contributors.first { it.factor == HealthspanFactor.STEPS }
        assertEquals(8_000.0, steps.sixMonth!!, 1e-9)
        assertNull(result.contributors.first { it.factor == HealthspanFactor.LEAN_BODY_MASS }.years)
    }

    /** Daily values; the zone and strength minutes come from one daily activity, so they are weekly ÷ 7. */
    private data class Habit(
        val sleepHours: Double = 7.0,
        val consistency: Double = 70.0,
        val zone13: Int = 100,
        val zone45: Int = 10,
        val strength: Int = 40,
        val steps: Int = 8_000,
        val vo2: Double = 44.0,
        val resting: Int = 60,
    )

    private fun day(date: LocalDate, habit: Habit): DaySummary {
        val asleep = (habit.sleepHours * 60).toLong().minutes
        val epoch = Instant.fromEpochSeconds(0)
        val sleep = SleepSession(
            "s$date", SleepKind.MAIN, epoch, epoch + asleep, emptyList(), emptyList(),
            Duration.ZERO, Metric.of(100, Confidence.HIGH), emptyList(), asleep, asleep,
        )
        // Whole minutes a day that add up to the weekly figure over any seven days.
        fun daily(weekly: Int) = weekly / 7 + if (date.toEpochDays().mod(7) < weekly % 7) 1 else 0
        val activities = listOf(
            activity("z$date", Sport.RUNNING, 0, ZoneMinutes.of(0, 0, daily(habit.zone13), 0, daily(habit.zone45), 0)),
            activity("w$date", Sport.STRENGTH, daily(habit.strength), ZoneMinutes.ZERO),
        )
        return emptyDay(date, AbsentReason.NOT_ENOUGH_DATA).copy(
            sleep = Metric.of(sleep, Confidence.HIGH),
            sleepConsistency = SleepConsistency(Metric.of(habit.consistency, Confidence.HIGH)),
            steps = Steps(Metric.of(habit.steps, Confidence.HIGH)),
            vo2Max = Vo2Max(Metric.of(habit.vo2, Confidence.MEDIUM)),
            heart = emptyDay(date, AbsentReason.NOT_ENOUGH_DATA).heart.copy(resting = RestingHeartRate(Metric.of(habit.resting, Confidence.HIGH))),
            activities = activities,
        )
    }

    private fun activity(id: String, sport: Sport, minutes: Int, zones: ZoneMinutes) = Activity(
        id = id,
        source = ActivitySource.MANUAL,
        sport = sport,
        sportConfidence = null,
        start = Instant.fromEpochSeconds(0),
        end = Instant.fromEpochSeconds(0) + (minutes * 60L).seconds,
        strain = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
        averageHeartRateBpm = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
        maxHeartRateBpm = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
        calories = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
        zoneMinutes = zones,
        heartRateRecovery = null,
    )

    private fun profile() = Profile(
        birthDate = LocalDate(1996, 6, 1),
        ageYears = null,
        sex = Sex.MALE,
        heightCm = 180.0,
        weightKg = 78.0,
        maxHeartRateBpm = null,
        customZones = emptyList(),
    )
}

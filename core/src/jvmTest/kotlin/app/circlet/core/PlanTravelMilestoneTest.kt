package app.circlet.core

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanTravelMilestoneTest {
    private val monday = LocalDate(2026, 12, 21)
    private val now = Instant.parse("2026-12-23T06:00:00Z")
    private val india = TimeZone.of("Asia/Kolkata")

    private fun day(offset: Int, asleepHours: Int, steps: Int, zones: ZoneMinutes): DaySummary {
        val base = emptyDay(LocalDate.fromEpochDays(monday.toEpochDays() + offset), AbsentReason.NOT_ENOUGH_DATA)
        val night = SleepSession(
            "n", SleepKind.MAIN, now, now + asleepHours.hours, emptyList(), emptyList(), Duration.ZERO,
            Metric.of(90, Confidence.HIGH), emptyList(), asleepHours.hours, asleepHours.hours,
        )
        return base.copy(
            sleep = Metric.of(night, Confidence.HIGH),
            steps = Steps(Metric.of(steps, Confidence.HIGH)),
            strain = base.strain.copy(score = Metric.of(10.0, Confidence.HIGH), zoneMinutes = zones),
        )
    }

    @Test
    fun planCountsTheWeekSoFar() {
        val week = listOf(day(0, 7, 9_000, ZoneMinutes.of(500, 30, 20, 10, 5, 1)), day(1, 6, 7_000, ZoneMinutes.of(500, 40, 0, 0, 0, 0)))
        fun progress(goal: PlanGoal, stepGoal: Int? = null) = planProgress(goal, week, setOf(monday, LocalDate(2026, 12, 1)), stepGoal)
        assertEquals(1, progress(PlanGoal.SLEEP))
        assertEquals(1, progress(PlanGoal.STEPS))
        assertEquals(2, progress(PlanGoal.STEPS, 6_000))
        assertEquals(100, progress(PlanGoal.EASY_ZONES))
        assertEquals(6, progress(PlanGoal.HARD_ZONES))
        assertEquals(1, progress(PlanGoal.JOURNAL))
        assertTrue(PlanGoal.entries.all { it.suggested in it.choices })
    }

    @Test
    fun travelIsMentionedUntilTheBodyClockCatchesUp() {
        val zones = mapOf(LocalDate(2026, 1, 1) to india, monday to TimeZone.of("Asia/Tokyo"))
        val east = travelShift(zones, now, LocalDate(2026, 12, 23))!!
        assertEquals(3.5, east.hours, 1e-9)
        assertEquals(LocalDate(2026, 12, 25), east.adjustedBy)
        assertNull(travelShift(zones, now, LocalDate(2026, 12, 26)))
        val west = travelShift(mapOf(LocalDate(2026, 1, 1) to india, monday to TimeZone.of("Europe/London")), now, monday)!!
        assertEquals(-5.5, west.hours, 1e-9)
        assertNull(travelShift(mapOf(monday to india), now, monday))
        assertNull(travelShift(mapOf(LocalDate(2026, 1, 1) to india, monday to TimeZone.of("Asia/Dubai")), now, monday)?.takeIf { it.hours > 0 })
    }

    @Test
    fun streaksForgiveTheDayInProgress() {
        val dates = setOf(LocalDate(2026, 12, 20), LocalDate(2026, 12, 21), LocalDate(2026, 12, 22), LocalDate(2026, 12, 1))
        assertEquals(3, dayStreak(dates, LocalDate(2026, 12, 22)))
        assertEquals(3, dayStreak(dates, LocalDate(2026, 12, 23)))
        assertEquals(0, dayStreak(dates, LocalDate(2026, 12, 24)))
        assertEquals(3, longestStreak(dates))
        assertEquals(0, longestStreak(emptySet()))
        assertEquals(Milestone(35, 30, 50), milestone(35))
        assertNull(milestone(0).reached)
    }

    @Test
    fun librariesHaveNoRepeatsAndFitTheTagLimit() {
        val behaviours = BEHAVIOUR_LIBRARY.values.flatten()
        assertEquals(behaviours.size, behaviours.map(::behaviourId).toSet().size)
        assertTrue(behaviours.filter { it.length > 24 }.toString(), behaviours.all { it.length <= 24 })
        val exercises = EXERCISE_LIBRARY.values.flatten()
        assertEquals(exercises.size, exercises.toSet().size)
        // The stored log separates fields, so a name must survive a round trip.
        val sets = exercises.map { StrengthSet(it, 5, 20.0) }
        assertEquals(sets, StrengthLog.decode(StrengthLog.encode(sets)))
    }
}

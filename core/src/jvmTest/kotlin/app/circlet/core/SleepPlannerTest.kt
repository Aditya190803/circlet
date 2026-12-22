package app.circlet.core

import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SleepPlannerTest {
    private val zone = TimeZone.of("Asia/Kolkata")
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDate(2026, 12, day).atTime(hour, minute).toInstant(zone)

    @Test
    fun bedtimeLeavesRoomForTheTimeUsuallyAwake() {
        val plan = planSleep(at(23, 6), 8.hours, SleepGoal.PEAK, listOf(90.0, 80.0, 100.0))
        assertEquals(at(22, 21, 6) + (2.0 / 3).minutes, plan.bedtime)
        assertEquals(90.0, plan.efficiencyPercent!!, 0.0)
    }

    @Test
    fun aSmallerGoalMeansALaterBedtime() {
        assertEquals(at(23, 0, 24), planSleep(at(23, 6), 8.hours, SleepGoal.GET_BY, emptyList()).bedtime)
        assertNull(planSleep(at(23, 6), 8.hours, SleepGoal.GET_BY, listOf(12.0)).efficiencyPercent)
    }

    @Test
    fun theNextClockTimeIsTodayOrTomorrow() {
        assertEquals(at(22, 23), nextClock(23 * 60, at(22, 20), zone))
        assertEquals(at(23, 6, 30), nextClock(6 * 60 + 30, at(22, 20), zone))
        assertEquals(at(23, 20), nextClock(20 * 60, at(22, 20), zone))
    }
}

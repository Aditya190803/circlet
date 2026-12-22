package app.circlet.analytics.strain

import app.circlet.core.Profile
import app.circlet.core.Sex
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayCaloriesTest {
    private val date = LocalDate(2026, 6, 15)
    private val profile = Profile(null, 35, Sex.MALE, 180.0, 80.0, null, emptyList())
    private val restingDay = List(1440) { 55.0 }

    @Test
    fun aDayInProgressCountsBasalEnergyOnlyForTheTimePassed() {
        val whole = dayCaloriesFromMinutes(restingDay, profile, date, 50.0, 185.0).value!!
        val half = dayCaloriesFromMinutes(restingDay, profile, date, 50.0, 185.0, elapsedMinutes = 720).value!!
        // Mifflin-St Jeor for this profile is 1,755 kcal a day.
        assertEquals(1755, whole)
        assertTrue("half $half", half in 877..878)
    }

    @Test
    fun aWalkBurnsWhatWhoopReportsForIt() {
        // WHOOP export: walks averaging 115-125 bpm have a median of 5.5 kcal a minute.
        val body = CalorieProfile(80.0, 180.0, 30.0, "male")
        val seconds = List(600) { it }
        val walk = Calories.estimateBoutCalories(seconds, seconds.map { 120.0 }, body, 190.0, 66.0)
        assertEquals(5.5, walk.kcal / 10, 0.3)
        // Below the point where the curve passes the resting rate, a bout still burns that rate.
        val seated = Calories.estimateBoutCalories(seconds, seconds.map { 70.0 }, body, 190.0, 66.0)
        assertTrue("seated ${seated.kcal}", seated.kcal / 10 in 1.0..1.6)
    }

    @Test
    fun elapsedMinutesStopsAtTheEndsOfTheDay() {
        val noon = date.atTime(12, 0).toInstant(TimeZone.UTC)
        assertEquals(720, elapsedMinutes(TimeZone.UTC, date, noon))
        assertEquals(1440, elapsedMinutes(TimeZone.UTC, date, noon + 86_400.seconds))
        assertEquals(0, elapsedMinutes(TimeZone.UTC, date, noon - 86_400.seconds))
    }
}

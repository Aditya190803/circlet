package app.circlet.ui.workout

import app.circlet.core.DistanceUnit
import app.circlet.core.RouteKind
import app.circlet.core.Sport
import app.circlet.core.StrengthLog
import app.circlet.core.StrengthSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityChoiceTest {
    @Test
    fun favouritesThenTheMostRecentComeFirstAndNothingIsListedTwice() {
        val choice = sportChoice("", setOf(Sport.YOGA), mapOf(Sport.YOGA to 9L, Sport.RUNNING to 1L, Sport.TENNIS to 5L))
        assertEquals(listOf(Sport.YOGA), choice.favourites)
        assertEquals(listOf(Sport.TENNIS, Sport.RUNNING), choice.recent)
        assertEquals(Sport.entries.size, (choice.favourites + choice.recent + choice.all).toSet().size)
        assertFalse(Sport.YOGA in choice.all)
    }

    @Test
    fun aSearchLooksThroughEverything() {
        val choice = sportChoice("run", setOf(Sport.RUNNING), emptyMap())
        assertEquals(listOf(Sport.RUNNING), choice.all)
        assertTrue(choice.favourites.isEmpty())
    }

    @Test
    fun aHeartRateFallsInItsZone() {
        val bounds = listOf(100, 120, 140, 160, 180, 200)
        assertEquals(listOf(0, 1, 1, 2, 5, 5), listOf(99, 100, 119, 120, 180, 230).map { zoneAt(it, bounds) })
        assertEquals("120 to 139 bpm", zoneRange(2, bounds))
    }

    @Test
    fun distancesFollowTheChosenUnit() {
        assertEquals("5.00", distanceIn(DistanceUnit.KILOMETRE, 5_000.0))
        assertEquals("3.11", distanceIn(DistanceUnit.MILE, 5_000.0))
        assertEquals(RoutePace("5:00", "min/km"), RoutePace.of(RouteKind.FOOT, 5_000.0, 1_500, DistanceUnit.KILOMETRE))
        assertEquals(RoutePace("8:03", "min/mi"), RoutePace.of(RouteKind.FOOT, 5_000.0, 1_500, DistanceUnit.MILE))
    }

    @Test
    fun theBestLiftLeavesOutTheWorkoutBeingRead() {
        val logs = mapOf("a" to StrengthLog.encode(listOf(StrengthSet("Squat", 1, 100.0))), "b" to StrengthLog.encode(listOf(StrengthSet("Squat", 1, 120.0))))
        assertEquals(mapOf("Squat" to 100.0), bestLifts(logs, "b"))
    }
}

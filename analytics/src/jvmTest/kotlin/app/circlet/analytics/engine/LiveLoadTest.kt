package app.circlet.analytics.engine

import app.circlet.analytics.strain.defaultZoneBounds
import app.circlet.analytics.workout.recordedActivity
import app.circlet.core.AbsentReason
import app.circlet.core.Activity
import app.circlet.core.ActivitySource
import app.circlet.core.DayInput
import app.circlet.core.DaySummary
import app.circlet.core.HeartRateZone
import app.circlet.core.LIVE_RESTING_MAX_AGE_DAYS
import app.circlet.core.LiveLoadAnchors
import app.circlet.core.Metric
import app.circlet.core.Profile
import app.circlet.core.RestingHeartRate
import app.circlet.core.Sample
import app.circlet.core.Sex
import app.circlet.core.Sport
import app.circlet.core.WorkoutPause
import app.circlet.core.ZoneMinutes
import app.circlet.core.emptyDay
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveLoadTest {
    private val engine = circletLiveLoadEngine()
    private val zone = TimeZone.UTC
    private val today = LocalDate(2026, 6, 15)
    private val profile = Profile(
        birthDate = null,
        ageYears = 30,
        sex = Sex.MALE,
        heightCm = 175.0,
        weightKg = 75.0,
        maxHeartRateBpm = 187,
        customZones = emptyList(),
    )

    private fun dayWithResting(date: LocalDate, rhr: Int?): DaySummary {
        val base = emptyDay(date, AbsentReason.NOT_ENOUGH_DATA)
        return if (rhr == null) base else base.copy(
            heart = base.heart.copy(resting = RestingHeartRate(Metric.of(rhr, app.circlet.core.Confidence.MEDIUM))),
        )
    }

    @Test
    fun liveStrainMatchesFinishedWorkoutForSteadyAndVariableBeats() {
        val anchors = LiveLoadAnchors(restingHeartRateBpm = 60.0, priorResting = List(14) { 60.0 })
        val start = today.atTime(8, 0).toInstant(zone)

        // 45 minutes at 150 bpm (rest 60, max 187) -> ~12.64 live and finished.
        val steadyBeats = List(45 * 60) { 150 }
        val steadySamples = steadyBeats.mapIndexed { i, bpm ->
            Sample(start.epochSeconds + i, bpm, emptyList(), null, null, null)
        }
        val finishedSteady = recordedActivity(
            samples = steadySamples,
            profile = profile,
            zone = zone,
            start = start,
            end = start + (45 * 60 - 1).seconds,
            sport = Sport.RUNNING,
            id = "steady",
            restingHeartRateBpm = anchors.restingHeartRateBpm,
            priorResting = anchors.priorResting,
        )
        val liveBatch = engine.load(steadyBeats, profile, today, anchors)
        val session = engine.startSession(profile, today, anchors)
        for (bpm in steadyBeats) session.append(bpm)
        val liveIncremental = session.current()

        assertEquals(finishedSteady.strain.value!!, liveBatch.strain.value!!, 1e-9)
        assertEquals(finishedSteady.strain.value!!, liveIncremental.strain.value!!, 1e-9)
        assertTrue("expected ~12.64, got ${liveBatch.strain.value}", liveBatch.strain.value!! in 12.4..12.9)
        assertEquals(finishedSteady.calories.value, liveBatch.calories.value)
        assertEquals(finishedSteady.calories.value, liveIncremental.calories.value)
        assertEquals(finishedSteady.zoneMinutes, liveBatch.zoneMinutes)
        assertEquals(finishedSteady.zoneMinutes, liveIncremental.zoneMinutes)

        // Variable HR across 35 minutes.
        val variableBeats = List(10 * 60) { 125 } + List(15 * 60) { 160 } + List(10 * 60) { 135 }
        val variableSamples = variableBeats.mapIndexed { i, bpm ->
            Sample(start.epochSeconds + i, bpm, emptyList(), null, null, null)
        }
        val finishedVar = recordedActivity(
            samples = variableSamples,
            profile = profile,
            zone = zone,
            start = start,
            end = start + (35 * 60 - 1).seconds,
            sport = Sport.CYCLING,
            id = "var",
            restingHeartRateBpm = anchors.restingHeartRateBpm,
            priorResting = anchors.priorResting,
        )
        val liveVar = engine.load(variableBeats, profile, today, anchors)
        assertEquals(finishedVar.strain.value!!, liveVar.strain.value!!, 1e-9)
        assertEquals(finishedVar.calories.value, liveVar.calories.value)
        assertEquals(finishedVar.zoneMinutes, liveVar.zoneMinutes)

        // End-to-end check against CircletDayEngine.computeDay for a recorded manual workout.
        val dayHistory = (14 downTo 1).map { ago -> dayWithResting(today.minus(ago, DateTimeUnit.DAY), 60) }
        val manual = Activity(
            id = "m-live",
            source = ActivitySource.MANUAL,
            sport = Sport.RUNNING,
            sportConfidence = null,
            start = start,
            end = start + (45 * 60 - 1).seconds,
            strain = liveBatch.strain,
            averageHeartRateBpm = Metric.of(150, app.circlet.core.Confidence.MEDIUM),
            maxHeartRateBpm = Metric.of(150, app.circlet.core.Confidence.MEDIUM),
            calories = liveBatch.calories,
            zoneMinutes = liveBatch.zoneMinutes,
            heartRateRecovery = null,
        )
        // Build samples with resting night (60 bpm) plus the 45-minute run so DayEngine computes resting = 60.
        val sleepStart = today.atTime(0, 0).toInstant(zone).epochSeconds
        val nightSamples = (0 until 6 * 3600).map { s ->
            Sample(sleepStart + s, 60, emptyList(), app.circlet.core.GravityVector(0.01f, 0.01f, 0.99f), null, null)
        }
        val computed = CircletDayEngine().computeDay(
            DayInput(
                date = today,
                zone = zone,
                samples = nightSamples + steadySamples,
                profile = profile,
                history = dayHistory,
                manualActivities = listOf(manual),
                now = start + 60.minutes,
            ),
        )
        val recomputed = computed.activities.single { it.id == "m-live" }
        assertEquals(60, computed.heart.resting.bpm.value)
        assertEquals(recomputed.strain.value!!, liveIncremental.strain.value!!, 1e-9)
        assertEquals(recomputed.calories.value, liveIncremental.calories.value)
        assertEquals(recomputed.zoneMinutes, liveIncremental.zoneMinutes)
    }

    @Test
    fun pausedBeatsOmittedLiveMatchFinishedWorkoutWithPause() {
        val anchors = LiveLoadAnchors(restingHeartRateBpm = 60.0, priorResting = List(14) { 60.0 })
        val start = today.atTime(9, 0).toInstant(zone)
        val pauseStart = start + 15.minutes
        val pauseEnd = start + 25.minutes
        val end = start + 40.minutes - 1.seconds
        val allSamples = (0 until 40 * 60).map { s ->
            val t = start.epochSeconds + s
            val paused = t in pauseStart.epochSeconds until pauseEnd.epochSeconds
            Sample(t, if (paused) 180 else 145, emptyList(), null, null, null)
        }
        val finished = recordedActivity(
            samples = allSamples,
            profile = profile,
            zone = zone,
            start = start,
            end = end,
            sport = Sport.RUNNING,
            id = "paused",
            restingHeartRateBpm = anchors.restingHeartRateBpm,
            priorResting = anchors.priorResting,
            pauses = listOf(WorkoutPause(pauseStart, pauseEnd)),
        )
        // Live controller omits paused beats, leaving the 30 active minutes.
        val activeBeats = List(30 * 60) { 145 }
        val live = engine.load(activeBeats, profile, today, anchors)
        assertEquals(finished.strain.value!!, live.strain.value!!, 1e-9)
        assertEquals(finished.zoneMinutes, live.zoneMinutes)
    }

    @Test
    fun missingRestingOrMaxHrKeepsStrainAndCaloriesAbsent() {
        val beats = List(20 * 60) { 150 }
        val noResting = engine.load(beats, profile, today, LiveLoadAnchors(restingHeartRateBpm = null))
        assertNull(noResting.strain.value)
        assertEquals(AbsentReason.NOT_ENOUGH_DATA, noResting.strain.absentReason)
        assertNull(noResting.calories.value)
        // Max-HR fallback zones still work without a resting rate.
        assertEquals(20, noResting.zoneMinutes.total)
        assertEquals(4, engine.zoneOf(150, profile, today, LiveLoadAnchors(null)))

        val noMax = profile.copy(ageYears = null, maxHeartRateBpm = null)
        val missingMax = engine.load(beats, noMax, today, LiveLoadAnchors(60.0))
        assertNull(missingMax.strain.value)
        assertNull(missingMax.calories.value)
        assertNull(engine.zoneOf(150, noMax, today, LiveLoadAnchors(60.0)))
    }

    @Test
    fun anchorsUseTodayElseMostRecentDayWithinMaxAgeWithoutDoubleCounting() {
        // 14 prior nights ending yesterday, today has no resting HR yet.
        val fourteenEarlier = (14 downTo 1).map { ago -> dayWithResting(today.minus(ago, DateTimeUnit.DAY), 60) }
        val fromYesterday = liveAnchors(fourteenEarlier + dayWithResting(today, null), today)
        assertEquals(60.0, fromYesterday.restingHeartRateBpm!!, 0.0)
        // 13 in priorResting + 1 in restingHeartRateBpm = 14 distinct nights (activates reserve zones).
        assertEquals(13, fromYesterday.priorResting.size)

        // Only 13 nights ending yesterday -> 12 in prior + 1 in resting = 13 (< 14 -> max-HR fallback).
        val thirteenEarlier = (13 downTo 1).map { ago -> dayWithResting(today.minus(ago, DateTimeUnit.DAY), 60) }
        val shortHistory = liveAnchors(thirteenEarlier, today)
        assertEquals(60.0, shortHistory.restingHeartRateBpm!!, 0.0)
        assertEquals(12, shortHistory.priorResting.size)

        // Exactly at max age (14 days old) still anchors; 15 days old is stale and returns null.
        val atBoundary = liveAnchors(listOf(dayWithResting(today.minus(LIVE_RESTING_MAX_AGE_DAYS, DateTimeUnit.DAY), 58)), today)
        assertEquals(58.0, atBoundary.restingHeartRateBpm!!, 0.0)
        val tooOld = liveAnchors(listOf(dayWithResting(today.minus(LIVE_RESTING_MAX_AGE_DAYS + 1, DateTimeUnit.DAY), 58)), today)
        assertNull(tooOld.restingHeartRateBpm)
    }

    @Test
    fun liveZonesAndZoneOfAgreeAcrossMaxHrReserveAndCustomZones() {
        val roundProfile = profile.copy(maxHeartRateBpm = 200)
        // Before 14 nights: max-HR fallback starts zone 1 at 50% (100 bpm).
        val preReserve = LiveLoadAnchors(60.0, List(12) { 60.0 })
        assertEquals(0, engine.zoneOf(99, roundProfile, today, preReserve))
        assertEquals(1, engine.zoneOf(100, roundProfile, today, preReserve))
        assertEquals(1, engine.zoneOf(116, roundProfile, today, preReserve))

        // At 14 nights: reserve zones start zone 1 at 40% HRR = 60 + 0.4 * 140 = 116 bpm.
        val reserve = LiveLoadAnchors(60.0, List(13) { 60.0 })
        val bounds = defaultZoneBounds(roundProfile, today, List(14) { 60.0 })!!
        assertEquals(listOf(116, 144, 158, 172, 186, 200), bounds)
        assertEquals(0, engine.zoneOf(115, roundProfile, today, reserve))
        assertEquals(1, engine.zoneOf(116, roundProfile, today, reserve))
        assertEquals(2, engine.zoneOf(144, roundProfile, today, reserve))
        assertEquals(5, engine.zoneOf(186, roundProfile, today, reserve))

        // Custom zones override both.
        val custom = (1..5).map { z -> HeartRateZone(z, 90 + z * 15, 105 + z * 15) }
        val customProfile = roundProfile.copy(customZones = custom)
        assertEquals(0, engine.zoneOf(104, customProfile, today, reserve))
        assertEquals(1, engine.zoneOf(105, customProfile, today, reserve))
        assertEquals(5, engine.zoneOf(165, customProfile, today, reserve))
    }

    @Test
    fun incrementalTwoHourSessionMatchesBatchAndStaysFast() {
        val anchors = LiveLoadAnchors(55.0, List(14) { 55.0 })
        val beats = List(2 * 3600) { i ->
            when {
                i % 300 == 0 -> 0 // off-wrist dropout
                i < 1800 -> 125
                i < 5400 -> 155
                else -> 130
            }
        }
        val started = System.nanoTime()
        val session = engine.startSession(profile, today, anchors)
        var last = session.current()
        for (bpm in beats) last = session.append(bpm)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000

        val batch = engine.load(beats, profile, today, anchors)
        assertEquals(batch.strain.value!!, last.strain.value!!, 1e-12)
        assertEquals(batch.calories.value, last.calories.value)
        assertEquals(batch.zoneMinutes, last.zoneMinutes)
        assertTrue("2-hour incremental replay took ${elapsedMs}ms", elapsedMs < 1_000)
    }
}

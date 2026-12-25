package app.circlet.data

import app.circlet.core.Profile
import app.circlet.core.rescores
import app.circlet.core.Sex
import app.circlet.data.codec.ProfileCodec
import app.circlet.core.AbsentReason
import app.circlet.core.Activity
import app.circlet.core.ActivitySource
import app.circlet.core.Confidence
import app.circlet.core.LiveWorkout
import app.circlet.core.WorkoutPause
import app.circlet.core.GravityVector
import app.circlet.core.HealthKind
import app.circlet.core.Metric
import app.circlet.core.MetricKind
import app.circlet.core.MetricReference
import app.circlet.core.ReferenceRange
import app.circlet.core.Sample
import app.circlet.core.SleepCycle
import app.circlet.core.SleepEpoch
import app.circlet.core.SleepKind
import app.circlet.core.SleepSession
import app.circlet.core.SleepStage
import app.circlet.core.SkinTempFlag
import app.circlet.core.SkinTemperature
import app.circlet.core.Sport
import app.circlet.core.ZoneMinutes
import app.circlet.core.emptyDay
import app.circlet.data.codec.ActivityCodec
import app.circlet.data.codec.DayCodec
import app.circlet.data.codec.LiveCodec
import app.circlet.data.codec.packGravity
import app.circlet.data.codec.packRr
import app.circlet.data.codec.toEntity
import app.circlet.data.codec.toSample
import app.circlet.data.codec.unpackGravity
import app.circlet.data.codec.unpackRr
import app.circlet.data.db.CircletDatabase
import app.circlet.data.db.CircletMigrations
import app.circlet.core.ADDED_NAP_ID_PREFIX
import app.circlet.core.ENTERED_SLEEP_ID_PREFIX
import app.circlet.data.health.HealthRecordClient
import app.circlet.data.health.HealthWrite
import app.circlet.data.health.healthWrites
import app.circlet.data.health.writeMeasured
import app.circlet.data.pipeline.affectedDates
import app.circlet.data.pipeline.sampleWindow
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Robolectric supplies a real org.json. The Android unit-test stubs return null from JSONObject.toString. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PureTest {
    @Test
    fun profileKeepsLeanMassAndOlderProfilesReadWithoutIt() {
        val profile = Profile(LocalDate(1996, 6, 1), null, Sex.MALE, 180.0, 78.0, null, emptyList(), leanMassPercent = 73.4)
        assertEquals(profile, ProfileCodec.decode(ProfileCodec.encode(profile)))
        val older = ProfileCodec.encode(profile.copy(leanMassPercent = null))
        assertEquals(null, ProfileCodec.decode(older).leanMassPercent)
        assertEquals(null, ProfileCodec.decode(older).name)
        val named = profile.copy(name = "Sam Lee")
        assertEquals(named, ProfileCodec.decode(ProfileCodec.encode(named)))
        assertEquals(false, profile.rescores(named))
        assertEquals(true, profile.rescores(named.copy(weightKg = 80.0)))
    }

    private val zone = TimeZone.of("Asia/Kolkata")
    private val date = LocalDate(2026, 6, 15)

    @Test
    fun rrAndGravityRoundTrip() {
        val rr = listOf(200, 1000, 2500)
        assertEquals(rr, unpackRr(packRr(rr)))
        assertNull(packRr(emptyList()))
        val gravity = GravityVector(-0.25f, 0.5f, 0.97f)
        assertEquals(gravity, unpackGravity(packGravity(gravity)))
        assertNull(unpackGravity(null))
    }

    @Test
    fun eveningSampleDirtiesTheNextMorningToo() {
        val evening = LocalDateTime(date.year, date.month, date.day, 18, 0).toInstant(zone).epochSeconds
        val before = LocalDateTime(date.year, date.month, date.day, 17, 59).toInstant(zone).epochSeconds
        assertEquals(setOf(date, date.plus(1, DateTimeUnit.DAY)), affectedDates(listOf(evening), zone))
        assertEquals(setOf(date), affectedDates(listOf(before), zone))
        val window = sampleWindow(date, zone)
        val prev = date.minus(1, DateTimeUnit.DAY)
        assertEquals(LocalDateTime(prev.year, prev.month, prev.day, 18, 0).toInstant(zone).epochSeconds, window.first)
        assertEquals(date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone).epochSeconds - 1, window.last)
    }

    @Test
    fun schemaVersionHasNoMissingMigrations() {
        assertEquals(5, CircletDatabase.VERSION)
        assertTrue(CircletMigrations.missingSteps().isEmpty())
    }

    @Test
    fun dayCodecRoundTripsAbsenceAndASession() {
        val absent = emptyDay(date, AbsentReason.NOT_WORN)
        assertEquals(absent, DayCodec.decode(DayCodec.encode(absent)))
        val start = LocalDateTime(date.year, date.month, date.day, 23, 0).toInstant(zone)
        val session = SleepSession(
            id = "night",
            kind = SleepKind.MAIN,
            start = start,
            end = start + 2.hours,
            epochs = listOf(SleepEpoch(start, SleepStage.REM, 2.hours)),
            cycles = listOf(SleepCycle(1, start, start + 2.hours)),
            latency = 12.minutes,
            efficiency = Metric.of(91, Confidence.HIGH),
            wakeEvents = emptyList(),
            timeInBed = 2.hours,
            timeAsleep = 2.hours,
        )
        val activity = Activity(
            id = "run",
            source = ActivitySource.AUTO,
            sport = Sport.RUNNING,
            sportConfidence = Confidence.MEDIUM,
            start = start,
            end = start + 30.minutes,
            strain = Metric.of(8.5, Confidence.MEDIUM),
            averageHeartRateBpm = Metric.of(150, Confidence.HIGH),
            maxHeartRateBpm = Metric.of(172, Confidence.HIGH),
            calories = Metric.of(240, Confidence.LOW),
            zoneMinutes = ZoneMinutes.of(0, 1, 2, 10, 15, 2),
            heartRateRecovery = null,
        )
        val day = absent.copy(
            sleep = Metric.of(session, Confidence.HIGH),
            sleepNeed = app.circlet.core.SleepNeed(
                Metric.of(11.hours, Confidence.LOW),
                session.start,
                app.circlet.core.SleepNeedBreakdown(
                    Metric.of(8.hours, Confidence.LOW),
                    6.hours,
                    15.minutes,
                    20.minutes,
                ),
            ),
            sleepDebt = app.circlet.core.SleepDebt(Metric.of(340.minutes, Confidence.LOW), 1),
            calories = Metric.of(240, Confidence.LOW),
            activities = listOf(activity),
            heartRateByMinute = listOf(null, 60, null),
        )
        assertEquals(day, DayCodec.decode(DayCodec.encode(day)))
    }

    @Test
    fun dayCodecRoundTripsSkinTemperatureAndReferences() {
        val day = emptyDay(date, AbsentReason.NOT_ENOUGH_DATA).copy(
            skinTemperature = SkinTemperature(
                deviation = Metric.of(0.4, Confidence.MEDIUM),
                baselineNights = 12,
                flag = SkinTempFlag.NORMAL,
            ),
            references = listOf(
                MetricReference(
                    kind = MetricKind.HRV,
                    personal = ReferenceRange(38.0, 52.0),
                    personalDays = 12,
                    ideal = ReferenceRange(19.0, 75.0),
                    idealLabel = "Typical adult range",
                    idealSource = "Nunan et al. 2010",
                    higherIsBetter = true,
                ),
                MetricReference(
                    kind = MetricKind.STRAIN,
                    personal = null,
                    personalDays = 3,
                    ideal = null,
                    idealLabel = null,
                    idealSource = null,
                    higherIsBetter = null,
                ),
            ),
        )
        assertEquals(day, DayCodec.decode(DayCodec.encode(day)))
    }

    @Test
    fun sampleEntityRoundTripsTheSkinTempCount() {
        val withCount = Sample(
            epochSecond = 1000,
            heartRateBpm = 60,
            rrIntervalsMs = emptyList(),
            gravity = null,
            optical = null,
            rawRecord = null,
            skinTempCount = 935,
        )
        assertEquals(935, withCount.toEntity().skinTempCount)
        assertEquals(withCount, withCount.toEntity().toSample())
        val withoutCount = withCount.copy(skinTempCount = null)
        assertNull(withoutCount.toEntity().skinTempCount)
        assertNull(withoutCount.toEntity().toSample().skinTempCount)
    }

    @Test
    fun healthWritesOmitAbsentValuesAndKeepStableIds() {
        val now = Instant.parse("2026-06-16T18:00:00Z")
        assertTrue(healthWrites(emptyDay(date, AbsentReason.NOT_WORN), zone, now).isEmpty())

        val day = measuredDay()
        val writes = healthWrites(day, TimeZone.UTC, now)
        assertEquals(writes.map { it.clientRecordId }, healthWrites(day, TimeZone.UTC, now).map { it.clientRecordId })
        assertEquals(
            setOf(
                HealthKind.SLEEP,
                HealthKind.RESTING_HEART_RATE,
                HealthKind.HRV,
                HealthKind.RESPIRATORY_RATE,
                HealthKind.ACTIVE_ENERGY,
                HealthKind.WORKOUTS,
                HealthKind.STEPS,
            ),
            writes.map { it.kind }.toSet(),
        )
        val sleep = writes.single { it.kind == HealthKind.SLEEP }
        assertEquals("circlet:sleep:night", sleep.clientRecordId)
        assertEquals(listOf(SleepStage.LIGHT, SleepStage.DEEP, SleepStage.REM), sleep.stages.map { it.stage })
        assertEquals(240.0, writes.single { it.kind == HealthKind.ACTIVE_ENERGY }.activeKcal)
        assertEquals(8000L, writes.single { it.kind == HealthKind.STEPS }.steps)

        val caloriesOnly = emptyDay(date, AbsentReason.NOT_ENOUGH_DATA).copy(calories = Metric.of(900, Confidence.LOW))
        assertTrue(healthWrites(caloriesOnly, TimeZone.UTC, now).none { it.kind == HealthKind.ACTIVE_ENERGY })

        val future = day.activities.single().copy(
            start = now + 1.hours,
            end = now + 2.hours,
        )
        assertTrue(healthWrites(day.copy(activities = listOf(future)), TimeZone.UTC, now).none { it.kind == HealthKind.WORKOUTS })

        val night = day.sleep.value!!
        val entered = day.copy(
            sleep = Metric.of(night.copy(id = "${ENTERED_SLEEP_ID_PREFIX}$date", epochs = emptyList()), Confidence.LOW),
            naps = listOf(night.copy(id = "${ADDED_NAP_ID_PREFIX}$date-1", kind = SleepKind.NAP, epochs = emptyList())),
        )
        assertTrue(healthWrites(entered, TimeZone.UTC, now).none { it.kind == HealthKind.SLEEP })
    }

    @Test
    fun healthExportUpsertsWithoutDeletingExistingRecords() = runBlocking {
        val client = RecordingClient()
        val writes = healthWrites(measuredDay(), TimeZone.UTC, Instant.parse("2026-06-16T18:00:00Z"))
        writeMeasured(client, writes)
        writeMeasured(client, writes)
        assertTrue(client.deleted.isEmpty())
        assertEquals(writes.size * 2, client.inserted.size)
    }

    @Test
    fun failedHealthInsertLeavesThePreviouslyExportedRecordsAlone() = runBlocking {
        val client = object : HealthRecordClient {
            var deletes = 0
            override suspend fun status(enabled: Boolean) = app.circlet.core.HealthConnectStatus(true, enabled, HealthKind.entries.toSet())
            override suspend fun delete(kind: HealthKind, clientRecordIds: List<String>) { deletes++ }
            override suspend fun insert(writes: List<HealthWrite>) { error("provider unavailable") }
        }
        val writes = healthWrites(measuredDay(), TimeZone.UTC, Instant.parse("2026-06-16T18:00:00Z"))
        val failure = runCatching { writeMeasured(client, writes) }.exceptionOrNull()
        assertNotNull(failure)
        assertEquals(0, client.deletes)
    }

    @Test
    fun pauseFieldsRoundTripAndOldRowsDecodeWithoutThem() {
        val start = Instant.parse("2026-06-15T12:00:00Z")
        val pause = WorkoutPause(start + 10.seconds, start + 40.seconds)
        val live = LiveWorkout(
            sport = Sport.YOGA,
            startedAt = start,
            heartRateBpm = 110,
            strain = 1.5,
            caloriesKcal = 12,
            zoneMinutes = ZoneMinutes.ZERO,
            averageHeartRateBpm = 100,
            maxHeartRateBpm = 110,
            pausedAt = start + 50.seconds,
            pausedSeconds = 30,
            pauses = listOf(pause),
        )
        val stored = LiveCodec.decode(LiveCodec.encode(live, 2, start.toEpochMilliseconds(), listOf(100, 110)))
        assertEquals(live, stored.workout)
        assertEquals(listOf(100, 110), stored.beats)
        assertEquals(2, stored.samples)

        val oldLive = """{"sport":"YOGA","startedAt":${start.toEpochMilliseconds()},"strain":1.5,"calories":12,"zones":[0,0,0,0,0,0],"samples":4,"lastTick":${start.toEpochMilliseconds()}}"""
        val legacy = LiveCodec.decode(oldLive)
        assertNull(legacy.workout.pausedAt)
        assertEquals(0L, legacy.workout.pausedSeconds)
        assertTrue(legacy.workout.pauses.isEmpty())
        assertTrue(legacy.beats.isEmpty())
        assertEquals(4, legacy.samples)

        val activity = Activity(
            id = "paused",
            source = ActivitySource.MANUAL,
            sport = Sport.YOGA,
            sportConfidence = null,
            start = start,
            end = start + 120.seconds,
            strain = Metric.of(2.0, Confidence.LOW),
            averageHeartRateBpm = Metric.of(100, Confidence.LOW),
            maxHeartRateBpm = Metric.of(110, Confidence.LOW),
            calories = Metric.of(20, Confidence.LOW),
            zoneMinutes = ZoneMinutes.ZERO,
            heartRateRecovery = null,
            pausedSeconds = 30,
            pauses = listOf(pause),
        )
        assertEquals(activity, ActivityCodec.decode(ActivityCodec.encode(activity)))

        val oldActivity = """{"id":"old","source":"MANUAL","sport":"YOGA","start":${start.toEpochMilliseconds()},"end":${(start + 60.seconds).toEpochMilliseconds()},"strain":{"confidence":"LOW","absent":"NOT_ENOUGH_DATA"},"average":{"confidence":"LOW","absent":"NOT_ENOUGH_DATA"},"max":{"confidence":"LOW","absent":"NOT_ENOUGH_DATA"},"calories":{"confidence":"LOW","absent":"NOT_ENOUGH_DATA"},"zones":[0,0,0,0,0,0]}"""
        val decoded = ActivityCodec.decode(oldActivity)
        assertEquals(0L, decoded.pausedSeconds)
        assertTrue(decoded.pauses.isEmpty())
        assertEquals("old", decoded.id)
    }

    private fun measuredDay() = run {
        val start = Instant.parse("2026-06-15T20:00:00Z")
        val session = SleepSession(
            id = "night",
            kind = SleepKind.MAIN,
            start = start,
            end = start + 8.hours,
            epochs = listOf(
                SleepEpoch(start, SleepStage.LIGHT, 3.hours),
                SleepEpoch(start + 3.hours, SleepStage.DEEP, 2.hours),
                SleepEpoch(start + 5.hours, SleepStage.REM, 3.hours),
            ),
            cycles = emptyList(),
            latency = 15.minutes,
            efficiency = Metric.of(90, Confidence.HIGH),
            wakeEvents = emptyList(),
            timeInBed = 8.hours,
            timeAsleep = 8.hours,
        )
        val activity = Activity(
            id = "run",
            source = ActivitySource.MANUAL,
            sport = Sport.RUNNING,
            sportConfidence = null,
            start = Instant.parse("2026-06-16T06:00:00Z"),
            end = Instant.parse("2026-06-16T06:40:00Z"),
            strain = Metric.of(10.0, Confidence.MEDIUM),
            averageHeartRateBpm = Metric.of(155, Confidence.HIGH),
            maxHeartRateBpm = Metric.of(178, Confidence.HIGH),
            calories = Metric.of(240, Confidence.LOW),
            zoneMinutes = ZoneMinutes.ZERO,
            heartRateRecovery = null,
        )
        emptyDay(LocalDate(2026, 6, 16), AbsentReason.NOT_ENOUGH_DATA).copy(
            sleep = Metric.of(session, Confidence.HIGH),
            heart = app.circlet.core.DayHeart(
                resting = app.circlet.core.RestingHeartRate(Metric.of(48, Confidence.HIGH)),
                hrv = app.circlet.core.Hrv(
                    rmssdMs = Metric.of(62.0, Confidence.HIGH),
                    sdnnMs = Metric.of(70.0, Confidence.MEDIUM),
                    frequency = null,
                ),
                respiratoryRate = app.circlet.core.RespiratoryRate(Metric.of(14.5, Confidence.MEDIUM)),
                averageBpm = Metric.of(70, Confidence.MEDIUM),
                maxBpm = Metric.of(178, Confidence.HIGH),
            ),
            steps = app.circlet.core.Steps(Metric.of(8000, Confidence.LOW)),
            activities = listOf(activity),
        )
    }
}

private class RecordingClient : HealthRecordClient {
    val deleted = mutableListOf<Pair<HealthKind, List<String>>>()
    val inserted = mutableListOf<HealthWrite>()
    override suspend fun status(enabled: Boolean) = app.circlet.core.HealthConnectStatus(true, enabled, HealthKind.entries.toSet())

    override suspend fun delete(kind: HealthKind, clientRecordIds: List<String>) {
        deleted += kind to clientRecordIds
    }

    override suspend fun insert(writes: List<HealthWrite>) {
        inserted += writes
    }
}

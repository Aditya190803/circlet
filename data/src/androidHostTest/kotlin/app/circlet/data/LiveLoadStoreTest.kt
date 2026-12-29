package app.circlet.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.circlet.core.AbsentReason
import app.circlet.core.Confidence
import app.circlet.core.DayEngine
import app.circlet.core.DayInput
import app.circlet.core.DaySummary
import app.circlet.core.Healthspan
import app.circlet.core.InsightEngine
import app.circlet.core.JournalEntry
import app.circlet.core.JournalTag
import app.circlet.core.LIVE_RESTING_HISTORY_DAYS
import app.circlet.core.LIVE_RESTING_MAX_AGE_DAYS
import app.circlet.core.LiveLoad
import app.circlet.core.LiveLoadAnchors
import app.circlet.core.LiveLoadEngine
import app.circlet.core.LiveLoadSession
import app.circlet.core.ManualTimeSource
import app.circlet.core.Metric
import app.circlet.core.MetricKind
import app.circlet.core.PersonalRecord
import app.circlet.core.Profile
import app.circlet.core.RestingHeartRate
import app.circlet.core.Sample
import app.circlet.core.Sex
import app.circlet.core.StepReading
import app.circlet.core.TagCorrelation
import app.circlet.core.TrendPoint
import app.circlet.core.WeeklyRecap
import app.circlet.core.ZoneMinutes
import app.circlet.core.emptyDay
import app.circlet.data.codec.DayCodec
import app.circlet.data.db.DaySummaryEntity
import app.circlet.data.db.openMemoryDatabase
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LiveLoadStoreTest {
    private val zone = TimeZone.UTC
    private val today = LocalDate(2026, 6, 15)
    private val time = ManualTimeSource(today.atTime(12, 0).toInstant(zone), zone)
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun storedDay(date: LocalDate, rhr: Int?): DaySummaryEntity {
        val base = emptyDay(date, AbsentReason.NOT_ENOUGH_DATA)
        val summary = if (rhr == null) base else base.copy(
            heart = base.heart.copy(resting = RestingHeartRate(Metric.of(rhr, Confidence.MEDIUM))),
        )
        return DaySummaryEntity(date.toString(), 1, 0L, DayCodec.encode(summary))
    }

    private suspend fun open(
        seeded: List<DaySummaryEntity> = emptyList(),
        dayEngine: DayEngine = StubDayEngine(),
        liveEngine: RecordingLiveLoadEngine = RecordingLiveLoadEngine(),
    ): Pair<CircletData, RecordingLiveLoadEngine> {
        val db = openMemoryDatabase(context)
        for (row in seeded) db.days().upsert(row)
        val data = DataModule.open(
            context = context,
            dayEngine = dayEngine,
            insightEngine = StubInsights(),
            time = time,
            database = db,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            io = Dispatchers.IO,
            debounceMs = 50,
            startPipeline = false,
            liveLoadEngine = liveEngine,
        )
        data.awaitReady()
        return data to liveEngine
    }

    @Test(timeout = 60_000)
    fun missingRestingRatePassesNullAnchorAndReturnsAbsentStrain() = runBlocking {
        val (data, recorder) = open()
        try {
            val load = data.ports.liveLoad.load(10.minutes, List(600) { 150 })
            assertNull(recorder.lastAnchors!!.restingHeartRateBpm)
            assertEquals(emptyList<Double>(), recorder.lastAnchors!!.priorResting)
            assertNull(load.strain.value)
        } finally {
            data.close()
        }
    }

    @Test(timeout = 60_000)
    fun restingRateFallsBackToMostRecentEarlierDayAndRejectsStaleHistory() = runBlocking {
        // Yesterday has resting HR 58, 13 earlier days have 60; today is absent.
        val earlier = (14 downTo 2).map { ago -> storedDay(today.minus(ago, DateTimeUnit.DAY), 60) } +
            storedDay(today.minus(1, DateTimeUnit.DAY), 58) +
            storedDay(today, null)
        val (data, recorder) = open(seeded = earlier)
        try {
            val load = data.ports.liveLoad.load(5.minutes, List(300) { 150 })
            assertEquals(58.0, recorder.lastAnchors!!.restingHeartRateBpm!!, 0.0)
            assertEquals(13, recorder.lastAnchors!!.priorResting.size)
            assertEquals(58.0, load.strain.value!!, 0.0)
            // zoneOf uses the exact same cached anchors.
            assertEquals(3, data.ports.liveLoad.zoneOf(150))
            assertEquals(58.0, recorder.lastZoneAnchors!!.restingHeartRateBpm!!, 0.0)
        } finally {
            data.close()
        }

        // Only a 15-day-old resting rate exists -> older than LIVE_RESTING_MAX_AGE_DAYS -> null anchor.
        val stale = listOf(storedDay(today.minus(LIVE_RESTING_MAX_AGE_DAYS + 1, DateTimeUnit.DAY), 58))
        val (staleData, staleRecorder) = open(seeded = stale)
        try {
            val load = staleData.ports.liveLoad.load(5.minutes, List(300) { 150 })
            assertNull(staleRecorder.lastAnchors!!.restingHeartRateBpm)
            assertNull(load.strain.value)
        } finally {
            staleData.close()
        }
    }

    @Test(timeout = 60_000)
    fun recomputedDayUpdatesCachedRestingRateAndIncrementalSessionReusesAnchors() = runBlocking {
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val (data, recorder) = open(
            seeded = listOf(storedDay(yesterday, 62)),
            dayEngine = StubDayEngine(restingForToday = 56),
        )
        try {
            // Start incremental live session: seeded with yesterday's resting HR (62).
            val acc = data.ports.liveLoad.start()
            assertEquals(62.0, acc.onBeat(1.minutes, 150).strain.value!!, 0.0)
            assertEquals(62.0, acc.onBeat(2.minutes, 152).strain.value!!, 0.0)
            assertEquals(1, recorder.sessionCreations)
            assertEquals(2, recorder.appends)

            // Today's samples arrive and recompute today's resting HR (56).
            data.ports.samples.commit(
                listOf(Sample(today.atTime(6, 0).toInstant(zone).epochSeconds, 56, emptyList(), null, null, null)),
                emptyList(),
            )
            data.recomputeNow()

            // Next beat sees today's new resting HR (56) and yesterday (62) in priorResting.
            val after = acc.onBeat(3.minutes, 154)
            assertEquals(56.0, after.strain.value!!, 0.0)
            assertEquals(listOf(62.0), recorder.lastAnchors!!.priorResting)
            assertEquals(2, recorder.sessionCreations)
        } finally {
            data.close()
        }
    }

    @Test(timeout = 60_000)
    fun profileUpdateTakesEffectOnIncrementalSession() = runBlocking {
        val (data, recorder) = open(seeded = listOf(storedDay(today, 60)))
        try {
            val acc = data.ports.liveLoad.start()
            acc.onBeat(1.minutes, 150)
            assertEquals(1, recorder.sessionCreations)
            data.profile.update(Profile(null, 30, Sex.MALE, 180.0, 75.0, 190, emptyList()))
            acc.onBeat(2.minutes, 150)
            assertEquals(2, recorder.sessionCreations)
            assertEquals(190, recorder.lastProfile!!.maxHeartRateBpm)
        } finally {
            data.close()
        }
    }

    @Test(timeout = 60_000)
    fun daysOlderThanHistoryWindowAreNeitherLoadedAtStartNorCachedOnRecompute() = runBlocking {
        val tooOld = today.minus(LIVE_RESTING_HISTORY_DAYS + 1, DateTimeUnit.DAY)
        val atBoundary = today.minus(LIVE_RESTING_HISTORY_DAYS, DateTimeUnit.DAY)
        val (data, recorder) = open(
            seeded = listOf(
                storedDay(tooOld, 48),
                storedDay(atBoundary, 54),
                storedDay(today, 60),
            ),
            dayEngine = StubDayEngine(restingForToday = 50),
        )
        try {
            // On today: atBoundary (54) is loaded in priorResting, today (60) is the anchor.
            data.ports.liveLoad.load(5.minutes, List(300) { 150 })
            assertEquals(60.0, recorder.lastAnchors!!.restingHeartRateBpm!!, 0.0)
            assertEquals(listOf(54.0), recorder.lastAnchors!!.priorResting)

            // Recompute an older day outside the window: recordResting must not add it to the map.
            val wayOld = today.minus(LIVE_RESTING_HISTORY_DAYS + 5, DateTimeUnit.DAY)
            data.ports.samples.commit(
                listOf(Sample(wayOld.atTime(6, 0).toInstant(zone).epochSeconds, 50, emptyList(), null, null, null)),
                emptyList(),
            )
            data.recomputeNow()

            // Rewind clock by 1 day so tooOld sits inside [today-1 - 60 .. today-1]:
            // if tooOld had been loaded at startup it would now appear in priorResting, so its absence proves it was skipped.
            time.advance((-1).days)
            data.ports.liveLoad.load(5.minutes, List(300) { 150 })
            assertEquals(listOf(54.0), recorder.lastAnchors!!.priorResting)

            // Rewind further so wayOld sits inside the 60-day window: still absent from memory.
            time.advance((-4).days)
            data.ports.liveLoad.load(5.minutes, List(300) { 150 })
            assertEquals(listOf(54.0), recorder.lastAnchors!!.priorResting)
        } finally {
            data.close()
        }
    }
}

private class RecordingLiveLoadEngine : LiveLoadEngine {
    var lastAnchors: LiveLoadAnchors? = null
    var lastZoneAnchors: LiveLoadAnchors? = null
    var lastProfile: Profile? = null
    var sessionCreations = 0
    var appends = 0

    override fun load(
        heartRatesBpm: List<Int>,
        profile: Profile,
        on: LocalDate,
        anchors: LiveLoadAnchors,
    ): LiveLoad {
        lastAnchors = anchors
        lastProfile = profile
        return makeLoad(heartRatesBpm.size, anchors)
    }

    override fun zoneOf(bpm: Int, profile: Profile, on: LocalDate, anchors: LiveLoadAnchors): Int {
        lastZoneAnchors = anchors
        return 3
    }

    override fun startSession(profile: Profile, on: LocalDate, anchors: LiveLoadAnchors): LiveLoadSession {
        sessionCreations++
        lastAnchors = anchors
        lastProfile = profile
        return object : LiveLoadSession {
            private var n = 0
            override fun append(bpm: Int): LiveLoad {
                n++
                appends++
                return makeLoad(n, anchors)
            }
            override fun current(): LiveLoad = makeLoad(n, anchors)
        }
    }

    private fun makeLoad(n: Int, anchors: LiveLoadAnchors): LiveLoad {
        val rhr = anchors.restingHeartRateBpm
        val strain = if (n == 0 || rhr == null) {
            Metric.absent(AbsentReason.NOT_ENOUGH_DATA)
        } else {
            Metric.of(rhr, Confidence.MEDIUM)
        }
        return LiveLoad(strain, Metric.absent(AbsentReason.NOT_ENOUGH_DATA), ZoneMinutes.ZERO)
    }
}

private class StubDayEngine(private val restingForToday: Int? = null) : DayEngine {
    override val algorithmVersion: Int = 1
    override fun computeDay(input: DayInput): DaySummary {
        val base = emptyDay(input.date, AbsentReason.NOT_ENOUGH_DATA)
        return if (restingForToday == null) base else base.copy(
            heart = base.heart.copy(resting = RestingHeartRate(Metric.of(restingForToday, Confidence.MEDIUM))),
        )
    }
}

private class StubInsights : InsightEngine {
    override fun trend(days: List<DaySummary>, metric: MetricKind): List<TrendPoint> = emptyList()
    override fun records(days: List<DaySummary>): List<PersonalRecord> = emptyList()
    override fun weeklyRecap(weekStart: LocalDate, days: List<DaySummary>): WeeklyRecap = error("unused")
    override fun correlations(days: List<DaySummary>, tags: List<JournalTag>, entries: List<JournalEntry>): List<TagCorrelation> = emptyList()
    override fun recommendedBedtime(history: List<DaySummary>, zone: TimeZone, now: Instant): Instant? = null
    override fun halfHours(metric: MetricKind, day: DaySummary, history: List<DaySummary>, profile: Profile, phoneSteps: List<StepReading>, zone: TimeZone): List<Double?> = emptyList()
    override fun healthspan(days: List<DaySummary>, profile: Profile, today: LocalDate): Healthspan = error("unused")
}

package app.circlet.data

import app.circlet.core.Healthspan
import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.circlet.core.AbsentReason
import app.circlet.core.Activity
import app.circlet.core.ActivitySource
import app.circlet.core.Confidence
import app.circlet.core.DayEngine
import app.circlet.core.DayInput
import app.circlet.core.DaySummary
import app.circlet.core.DoubleTapAction
import app.circlet.core.GravityVector
import app.circlet.core.InsightEngine
import app.circlet.core.JournalEntry
import app.circlet.core.JournalTag
import app.circlet.core.LiveLoad
import app.circlet.core.LiveLoadAnchors
import app.circlet.core.LiveLoadEngine
import app.circlet.core.Metric
import app.circlet.core.MetricKind
import app.circlet.core.OpticalChannels
import app.circlet.core.Outcome
import app.circlet.core.PersonalRecord
import app.circlet.core.Profile
import app.circlet.core.RawRecord
import app.circlet.core.Sample
import app.circlet.core.Sex
import app.circlet.core.SleepEpoch
import app.circlet.core.SleepKind
import app.circlet.core.SleepSession
import app.circlet.core.SleepStage
import app.circlet.core.Sport
import app.circlet.core.StrapAlarm
import app.circlet.core.StrapEvent
import app.circlet.core.TagCorrelation
import app.circlet.core.TrendPoint
import app.circlet.core.UserSettings
import app.circlet.core.WeeklyRecap
import app.circlet.core.ZoneMinutes
import app.circlet.core.emptyDay
import app.circlet.data.codec.toSample
import app.circlet.data.codec.DayCodec
import app.circlet.data.db.CircletMigrations
import app.circlet.data.db.Keys
import app.circlet.data.db.openMemoryDatabase
import app.circlet.data.db.openNamedDatabase
import app.circlet.data.repo.MetricsRepositoryImpl
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StoreTest {
    private val zone = TimeZone.UTC
    private val time = app.circlet.core.ManualTimeSource(Instant.parse("2026-06-15T12:00:00Z"), zone)
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test(timeout = 60_000)
    fun archivedBaselineSurvivesUnpairRepairAndAlgorithmUpgrade() = runBlocking {
        val filename = "baseline-repair-${System.nanoTime()}.db"
        val first = open(fileName = filename)
        val today = time.now().toLocalDateTime(zone).date
        val saved = (14 downTo 1).map { ago ->
            val date = today.minus(ago, DateTimeUnit.DAY)
            val summary = emptyDay(date, AbsentReason.NOT_ENOUGH_DATA).copy(
                recovery = app.circlet.core.Recovery(Metric.of(70, Confidence.HIGH),
                    app.circlet.core.CalibrationStatus.READY, emptyList()),
            )
            app.circlet.data.db.DaySummaryEntity(date.toString(), 1, time.now().toEpochMilliseconds(), DayCodec.encode(summary))
        }
        saved.forEach { first.data.database.days().upsert(it) }
        first.data.ports.prefs.setPairedAddress("AA:BB:CC:DD:EE:01")
        first.data.ports.prefs.setPairedAddress(null)
        first.data.ports.prefs.setPairedGeneration(null)
        first.data.ports.prefs.setStrapName(null)
        first.close()
        val second = open(fileName = filename)
        try {
            second.data.ports.prefs.setPairedAddress("AA:BB:CC:DD:EE:01")
            second.engine.version = 2
            val metrics = second.data.metrics as MetricsRepositoryImpl
            metrics.settle()
            saved.forEach { row -> assertEquals(row, second.data.database.days().get(row.date)) }
            assertTrue(second.engine.calls.isEmpty())
            assertTrue(second.data.database.dirty().dates().isEmpty())
            second.data.ports.samples.commit(listOf(sample(time.now().epochSeconds, 70, listOf(800))), emptyList())
            second.data.recomputeNow()
            assertEquals(14, second.engine.histories.getValue(today).count { it.recovery.score.present })
        } finally { second.close() }
    }

    @Test(timeout = 60_000)
    fun algorithmUpgradeRecomputesEveryStaleDayOldestFirst() = runBlocking {
        val opened = open()
        try {
            val today = time.now().toLocalDateTime(zone).date
            val days = (2L downTo 0L).map { today.minus(it, DateTimeUnit.DAY) }
            opened.data.ports.samples.commit(
                days.map { sample(LocalDateTime(it.year, it.month, it.day, 3, 0).toInstant(zone).epochSeconds, 60, listOf(1000)) },
                emptyList(),
            )
            opened.data.recomputeNow()
            opened.engine.version = 2
            opened.engine.calls.clear()

            (opened.data.metrics as MetricsRepositoryImpl).noteStale(today)
            opened.data.recomputeNow()

            assertEquals(days, opened.engine.calls.toList())
        } finally { opened.close() }
    }

    @Test(timeout = 60_000)
    fun openingAfterAnUpgradeRescoresStoredDaysWithoutAnyoneReadingThem() = runBlocking {
        val fileName = "circlet-upgrade-start.db"
        val date = LocalDate(2026, 6, 14)
        var opened = open(fileName = fileName)
        try {
            val stale = DayCodec.encode(emptyDay(date, AbsentReason.NOT_ENOUGH_DATA))
            opened.data.database.days().upsert(app.circlet.data.db.DaySummaryEntity(date.toString(), 0, 0, stale))
            opened.close()
            opened = open(fileName = fileName, startPipeline = true)
            while (opened.data.database.days().get(date.toString())!!.algorithmVersion != 1) kotlinx.coroutines.delay(20)
        } finally {
            opened.close()
            context.deleteDatabase(fileName)
        }
    }

    @Test(timeout = 60_000)
    fun gen5SamplesAndPacketKindsRoundTripWithoutMixingTemperatureUnits() = runBlocking {
        val opened = open()
        try {
            val epoch = time.now().epochSeconds
            val row = sample(epoch, 70, listOf(800)).copy(
                generation = app.circlet.core.StrapGeneration.GEN5,
                skinTemperatureCentiC = 3057,
                bandState = 2,
            )
            val raws = listOf(18, 26).map { version ->
                RawRecord(epoch, byteArrayOf(0x2F, version.toByte(), 0, 1, 0, 0, 0), app.circlet.core.StrapGeneration.GEN5)
            }
            opened.data.ports.samples.commit(listOf(row), raws)
            val stored = opened.data.database.samples().range(epoch, epoch).single()
            val decoded = stored.toSample()
            assertEquals(row.copy(rawRecord = null), decoded)
            assertNull(stored.skinTempCount)
            opened.data.database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM raw_records WHERE epochSecond = $epoch").use {
                assertTrue(it.moveToFirst())
                assertEquals(2, it.getInt(0))
            }
        } finally { opened.close() }
    }

    @Test(timeout = 60_000)
    fun pairedGenerationSurvivesReopeningAndCanBeCleared() = runBlocking {
        val filename = "gen5-pairing-${System.nanoTime()}.db"
        val first = open(fileName = filename)
        first.data.ports.prefs.setPairedAddress("AA:BB:CC:DD:EE:01")
        first.data.ports.prefs.setPairedGeneration(app.circlet.core.StrapGeneration.GEN5)
        first.close()
        val second = open(fileName = filename)
        try {
            assertEquals(app.circlet.core.StrapGeneration.GEN5, second.data.ports.prefs.pairedGeneration())
            second.data.ports.prefs.setPairedGeneration(null)
            assertNull(second.data.ports.prefs.pairedGeneration())
        } finally { second.close() }
    }

    @Test(timeout = 60_000)
    fun migrationThreeToFourKeepsLegacyCountsAndRawBytes() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE samples (epochSecond INTEGER PRIMARY KEY NOT NULL, skinTempCount INTEGER)")
                    db.execSQL("CREATE TABLE raw_records (epochSecond INTEGER PRIMARY KEY NOT NULL, bytes BLOB NOT NULL)")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        try {
            val db = helper.writableDatabase
            db.execSQL("INSERT INTO samples VALUES (1000, 935)")
            db.execSQL("INSERT INTO raw_records VALUES (1000, X'2F18')")
            CircletMigrations.MIGRATION_3_4.migrate(db)
            db.query("SELECT skinTempCount, generation, skinTemperatureCentiC, bandState FROM samples").use {
                assertTrue(it.moveToFirst())
                assertEquals(935, it.getInt(0))
                assertEquals("GEN4", it.getString(1))
                assertTrue(it.isNull(2)); assertTrue(it.isNull(3))
            }
            db.query("SELECT archiveKey, bytes FROM raw_records").use {
                assertTrue(it.moveToFirst())
                assertEquals("1000", it.getString(0))
                assertTrue(byteArrayOf(0x2F, 0x18).contentEquals(it.getBlob(1)))
            }
        } finally { helper.close() }
    }

    @Test(timeout = 60_000)
    fun rangeReadUsesThePrimaryKey() = runBlocking {
        val db = openMemoryDatabase(context)
        try {
            val cursor = db.openHelper.readableDatabase.query(
                "EXPLAIN QUERY PLAN SELECT * FROM samples WHERE epochSecond BETWEEN 0 AND 10 ORDER BY epochSecond",
            )
            val plan = buildString {
                while (cursor.moveToNext()) {
                    for (column in 0 until cursor.columnCount) append(cursor.getString(column)).append(' ')
                }
            }
            cursor.close()
            assertTrue(plan, plan.contains("PRIMARY KEY") || plan.contains("INDEX"))
            assertEquals("circlet", db.kv().get(Keys.SCHEMA))
            assertEquals("14", db.kv().get(Keys.RAW_RETENTION))
            assertTrue(db.journal().tags().any { it.id == "alcohol" && it.builtIn })
        } finally {
            db.close()
        }
    }

    @Test(timeout = 180_000)
    fun fullDayBatchedInsertAndRangeRead() = runBlocking {
        val opened = open()
        try {
            val date = LocalDate(2026, 6, 14)
            val start = date.atStartOfDayIn(zone).epochSeconds
            val samples = List(86_400) { index ->
                sample(start + index, heart = 50 + index % 15, rr = if (index == 12_345) listOf(812, 906) else emptyList())
            }
            opened.data.ports.samples.commit(samples, emptyList())
            val db = opened.data.database
            assertEquals(86_400L, db.samples().count(start, start + 86_399))
            val all = db.samples().range(start, start + 86_399)
            assertEquals(86_400, all.size)
            assertEquals(start, all.first().epochSecond)
            assertEquals(start + 86_399, all.last().epochSecond)
            assertEquals(listOf(812, 906), app.circlet.data.codec.unpackRr(all[12_345].rr))
            // Midnight through 23:59 includes the 18:00 boundary, so the next morning is dirty too.
            assertEquals(setOf(date.toString(), date.plus(1, DateTimeUnit.DAY).toString()), db.dirty().dates().toSet())
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun commitIsDurableAndKeepsTheExplicitRawBytes() = runBlocking {
        val opened = open()
        try {
            val epoch = LocalDateTime(2026, 6, 15, 12, 0).toInstant(zone).epochSeconds
            val row = sample(epoch, 61, listOf(1000)).copy(rawRecord = listOf(1, 2, 3))
            opened.data.ports.samples.commit(listOf(row), listOf(RawRecord(epoch, byteArrayOf(9, 9))))
            val db = opened.data.database
            assertEquals(1L, db.samples().count(epoch, epoch))
            assertTrue(byteArrayOf(9, 9).contentEquals(db.rawRecords().bytes(epoch)))
            opened.data.ports.events.record(StrapEvent.Battery(time.now(), 80.0))
            assertEquals("battery", db.strapEvents().all().single().kind)
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun recomputeRunsOldestFirstAndKeepsUserEdits() = runBlocking {
        val opened = open()
        try {
            val dates = listOf(LocalDate(2026, 6, 13), LocalDate(2026, 6, 11), LocalDate(2026, 6, 12))
            val samples = dates.map { sample(LocalDateTime(it.year, it.month, it.day, 12, 0).toInstant(zone).epochSeconds, 70, emptyList()) }
            opened.data.ports.samples.commit(samples, emptyList())
            opened.data.recomputeNow()
            assertEquals(dates.sorted(), opened.engine.calls.toList())

            val kept = LocalDate(2026, 6, 11)
            val auto = opened.data.ports.workouts.get("auto-$kept")
            assertNotNull(auto)
            opened.data.ports.workouts.update(auto!!.copy(sport = Sport.CYCLING))
            opened.engine.version = 2
            (opened.data.metrics as MetricsRepositoryImpl).noteStale(kept)
            assertTrue(opened.data.database.dirty().dates().contains(kept.toString()))
            opened.data.recomputeNow()
            val edited = opened.data.ports.workouts.get("auto-$kept")
            assertEquals(Sport.CYCLING, edited!!.sport)
            assertEquals(2, opened.data.database.days().get(kept.toString())!!.algorithmVersion)

            opened.data.ports.workouts.delete("auto-$kept")
            opened.data.recomputeNow()
            assertNull(opened.data.ports.workouts.get("auto-$kept"))

            val manual = manual(LocalDate(2026, 6, 12))
            opened.data.ports.workouts.insert(manual)
            opened.data.recomputeNow()
            assertTrue(opened.engine.manuals.contains(manual.id))
            assertEquals(Sport.YOGA, opened.data.ports.workouts.get(manual.id)!!.sport)
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun throwingEngineDoesNotSpin() = runBlocking {
        val opened = open()
        try {
            opened.engine.fail = true
            val date = LocalDate(2026, 6, 15)
            opened.data.ports.samples.commit(listOf(sample(LocalDateTime(date.year, date.month, date.day, 12, 0).toInstant(zone).epochSeconds, 60, emptyList())), emptyList())
            opened.data.recomputeNow()
            assertEquals(0, opened.engine.calls.size)
            assertTrue(opened.data.database.dirty().dates().isNotEmpty())
            opened.engine.fail = false
            opened.data.recomputeNow()
            assertEquals(listOf(date), opened.engine.calls.toList())
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 30_000)
    fun debounceCollapsesABurst() = runBlocking {
        val opened = open(debounceMs = 1_500, startPipeline = true)
        try {
            val first = LocalDate(2026, 6, 10)
            val second = LocalDate(2026, 6, 12)
            opened.data.ports.samples.commit(listOf(noon(first)), emptyList())
            opened.data.ports.samples.commit(listOf(noon(second)), emptyList())
            Thread.sleep(200)
            assertTrue(opened.engine.calls.isEmpty())
            val deadline = System.nanoTime() + 8_000_000_000L
            while (opened.engine.calls.size < 2 && System.nanoTime() < deadline) Thread.sleep(40)
            assertEquals(listOf(first, second), opened.engine.calls.toList())
            Thread.sleep(400)
            assertEquals(2, opened.engine.calls.size)
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 30_000)
    fun aDrainKeepsRecomputeWaitingUntilSampleCommitsGoQuiet() = runBlocking {
        val opened = open(debounceMs = 50, startPipeline = true, sampleQuietMs = 1_200)
        try {
            val day = LocalDate(2026, 6, 10)
            repeat(4) {
                opened.data.ports.samples.commit(listOf(noon(day)), emptyList())
                Thread.sleep(400)
            }
            assertTrue(opened.engine.calls.isEmpty())
            val deadline = System.nanoTime() + 8_000_000_000L
            while (opened.engine.calls.isEmpty() && System.nanoTime() < deadline) Thread.sleep(40)
            assertEquals(listOf(day), opened.engine.calls.toList())
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun retentionDropsRawRecordsBeforeSamples() = runBlocking {
        val opened = open()
        try {
            val recent = time.now().epochSeconds
            val old = (time.now() - 20.days).epochSeconds
            opened.data.ports.samples.commit(
                listOf(sample(recent, 60, emptyList()), sample(old, 60, emptyList())),
                listOf(RawRecord(recent, byteArrayOf(1)), RawRecord(old, byteArrayOf(2))),
            )
            opened.data.setRetention(sampleDays = null, rawDays = 1)
            assertNotNull(opened.data.database.rawRecords().bytes(recent))
            assertNull(opened.data.database.rawRecords().bytes(old))
            assertEquals(1L, opened.data.database.samples().count(old, old))
            opened.data.setRetention(sampleDays = 1, rawDays = 14)
            assertEquals(0L, opened.data.database.samples().count(old, old))
            assertEquals(1L, opened.data.database.samples().count(recent, recent))
            assertEquals(14L, opened.data.rawRetentionDays())
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun repositoriesPersistProfileJournalAlarmsAndSettings() = runBlocking {
        val opened = open()
        try {
            val data = opened.data
            assertTrue(data.journal.deleteTag("alcohol") is Outcome.Err)
            assertTrue(data.journal.saveTag(JournalTag("sauna", "Sauna", builtIn = false)) is Outcome.Ok)
            val today = LocalDate(2026, 6, 15)
            assertTrue(data.journal.saveEntry(JournalEntry(today, setOf("sauna"), "hot")) is Outcome.Ok)
            assertEquals("hot", data.database.journal().entry(today.toString())!!.note)
            val bad = Profile(null, 0, Sex.MALE, 180.0, 75.0, null, emptyList())
            assertTrue(data.profile.update(bad) is Outcome.Err)
            val good = Profile(null, 32, Sex.MALE, 180.0, 75.0, null, emptyList())
            assertTrue(data.profile.update(good) is Outcome.Ok)
            val settings = data.settings.settings.value.copy(doubleTap = DoubleTapAction.MARK_MOMENT)
            data.settings.update(settings)
            assertEquals(DoubleTapAction.MARK_MOMENT, data.ports.doubleTap.current())
            val load = data.ports.liveLoad.load(30.minutes, List(1_800) { 160 })
            assertTrue(load.strain.value!! > 0.0)
            assertNotNull(load.calories.value)
            data.ports.prefs.setPairedAddress("AA:BB:CC:DD:EE:FF")
            data.ports.prefs.setStrapName("Band")
            assertEquals("AA:BB:CC:DD:EE:FF", data.ports.prefs.pairedAddress())
            assertEquals("Band", data.ports.prefs.strapName())
            val alarm = StrapAlarm("am", LocalTime(13, 0), DayOfWeek.entries.toSet(), 10.minutes, true)
            assertTrue(data.alarms.set(alarm) is Outcome.Ok)
            assertEquals(alarm.id, data.alarms.next.value!!.alarm.id)
            assertEquals(listOf(alarm), data.ports.prefs.alarms())
            assertTrue(data.onboarding.setCompleted(true) is Outcome.Ok)
            assertEquals("true", data.database.kv().get(Keys.ONBOARDING))
            val stopped = data.workouts.start(Sport.YOGA).let {
                time.advance(25.minutes)
                data.workouts.stop()
            }
            assertTrue(stopped is Outcome.Ok)
            assertEquals(Sport.YOGA, (stopped as Outcome.Ok).value.sport)
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun alarmsRemoveDeletesTheRow() = runBlocking {
        val opened = open()
        try {
            val data = opened.data
            val first = StrapAlarm("one", LocalTime(6, 30), setOf(DayOfWeek.MONDAY), Duration.ZERO, true)
            val second = StrapAlarm("two", LocalTime(7, 30), setOf(DayOfWeek.MONDAY), Duration.ZERO, true)
            assertTrue(data.alarms.set(first) is Outcome.Ok)
            assertTrue(data.alarms.set(second) is Outcome.Ok)
            assertTrue(data.alarms.remove("missing") is Outcome.Err)
            assertTrue(data.alarms.remove("one") is Outcome.Ok)
            assertEquals(listOf("two"), data.alarms.alarms.value.map { it.id })
            assertEquals(listOf("two"), data.ports.prefs.alarms().map { it.id })
            assertNull(data.database.alarms().get("one"))
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun eveningSampleMarksTwoDays() = runBlocking {        val opened = open()
        try {
            val date = LocalDate(2026, 6, 15)
            val epoch = LocalDateTime(date.year, date.month, date.day, 18, 0).toInstant(zone).epochSeconds
            opened.data.ports.samples.commit(listOf(sample(epoch, 55, emptyList())), emptyList())
            assertEquals(setOf(date.toString(), date.plus(1, DateTimeUnit.DAY).toString()), opened.data.database.dirty().dates().toSet())
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 90_000)
    fun exportBackupAndRestoreRoundTrip() = runBlocking {
        val name = "circlet-roundtrip-${System.nanoTime()}.db"
        val opened = open(fileName = name)
        try {
            val data = opened.data
            val epoch = time.now().epochSeconds
            data.ports.samples.commit(listOf(sample(epoch, 77, listOf(1000))), listOf(RawRecord(epoch, byteArrayOf(4, 5))))
            data.recomputeNow()
            val folder = context.cacheDir.resolve("backups-${System.nanoTime()}")
            folder.mkdirs()
            val configured = data.portability.updateBackup(
                app.circlet.core.BackupSettings(true, 15.minutes, folder.absolutePath, null),
            )
            assertTrue(configured is Outcome.Ok)
            assertTrue(data.runDueBackup() is Outcome.Ok)
            repeat(7) {
                time.advance(16.minutes)
                assertTrue(data.runDueBackup() is Outcome.Ok)
            }
            val kept = folder.listFiles().orEmpty().filter { it.name.startsWith("circlet-backup-") }
            assertEquals(7, kept.size)
            val before = data.portability.backup.value.lastBackup
            assertTrue(data.runDueBackup() is Outcome.Ok)
            assertEquals(before, data.portability.backup.value.lastBackup)

            val exported = data.portability.exportDatabase()
            assertTrue(exported is Outcome.Ok)
            data.ports.samples.commit(listOf(sample(epoch, 10, emptyList())), emptyList())
            assertEquals(10, data.database.samples().range(epoch, epoch).single().heartRate)
            val restored = data.portability.restore((exported as Outcome.Ok).value.uri)
            assertTrue(restored.toString(), restored is Outcome.Ok)
            assertEquals(77, data.database.samples().range(epoch, epoch).single().heartRate)
            assertTrue(byteArrayOf(4, 5).contentEquals(data.database.rawRecords().bytes(epoch)))

            val bad = java.io.File(context.cacheDir, "not-a-db-${System.nanoTime()}")
            bad.writeBytes(ByteArray(40) { 1 })
            val rejected = data.portability.restore(bad.toURI().toString())
            assertTrue(rejected is Outcome.Err)
            assertEquals(77, data.database.samples().range(epoch, epoch).single().heartRate)
        } finally {
            opened.close()
            context.deleteDatabase(name)
        }
    }

    @Test(timeout = 60_000)
    fun replayingABatchReplacesTheSameSecond() = runBlocking {
        val opened = open()
        try {
            val epoch = LocalDateTime(2026, 6, 15, 12, 0).toInstant(zone).epochSeconds
            opened.data.ports.samples.commit(listOf(sample(epoch, 60, listOf(800))), emptyList())
            opened.data.ports.samples.commit(listOf(sample(epoch, 72, listOf(900))), emptyList())
            val rows = opened.data.database.samples().range(epoch, epoch)
            assertEquals(1, rows.size)
            assertEquals(72, rows.single().heartRate)
            assertEquals(2L, opened.data.database.dirty().generation(LocalDate(2026, 6, 15).toString()))
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun emptyStoreObservesAnAbsentDay() = runBlocking {
        val opened = open()
        try {
            val day = opened.data.metrics.observeDay(LocalDate(2026, 6, 15)).first()
            assertEquals(AbsentReason.NOT_ENOUGH_DATA, day.sleep.absentReason)
            assertTrue(day.activities.isEmpty())
            assertTrue(day.heartRateByMinute.isEmpty())
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun zoneChangeDirtiesTheDaysSamplesCanMoveTo() = runBlocking {
        val opened = open()
        try {
            val date = LocalDate(2026, 6, 15)
            val far = LocalDate(2026, 1, 2)
            val epoch = LocalDateTime(far.year, far.month, far.day, 2, 0).toInstant(zone).epochSeconds
            opened.data.ports.samples.commit(listOf(sample(epoch, 60, emptyList())), emptyList())
            opened.data.database.days().upsert(
                app.circlet.data.db.DaySummaryEntity(
                    date.toString(),
                    1,
                    time.now().toEpochMilliseconds(),
                    DayCodec.encode(emptyDay(date, AbsentReason.NOT_ENOUGH_DATA)),
                ),
            )
            for (iso in opened.data.database.dirty().dates()) {
                val generation = opened.data.database.dirty().generation(iso) ?: continue
                opened.data.database.dirty().clear(iso, generation)
            }
            opened.data.noteZone(TimeZone.UTC)
            assertTrue(opened.data.database.dirty().dates().isEmpty())
            assertEquals("UTC", opened.data.database.kv().get(Keys.ZONE))
            opened.data.noteZone(TimeZone.of("America/New_York"))
            val dirty = opened.data.database.dirty().dates().toSet()
            assertTrue(dirty.contains(date.toString()))
            assertTrue(dirty.contains(date.minus(1, DateTimeUnit.DAY).toString()))
            assertTrue(dirty.contains(date.plus(1, DateTimeUnit.DAY).toString()))
            assertTrue(dirty.contains(far.toString()))
            assertTrue(dirty.contains(far.minus(1, DateTimeUnit.DAY).toString()))
            val generation = opened.data.database.dirty().generation(date.toString())
            opened.data.noteZone(TimeZone.of("America/New_York"))
            assertEquals(generation, opened.data.database.dirty().generation(date.toString()))
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun migrationOneToTwoKeepsSamplesAndAddsTheSkinTempColumn() {
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `samples` (`epochSecond` INTEGER PRIMARY KEY NOT NULL, " +
                            "`heartRate` INTEGER, `rr` BLOB, `gravity` BLOB, `green` INTEGER, " +
                            "`red` INTEGER, `infrared` INTEGER, `ambient` INTEGER)",
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = factory.create(config)
        val db = helper.writableDatabase
        try {
            db.execSQL("INSERT INTO samples (epochSecond, heartRate) VALUES (1000, 60)")
            CircletMigrations.MIGRATION_1_2.migrate(db)
            val cursor = db.query("SELECT epochSecond, heartRate, skinTempCount FROM samples")
            assertTrue(cursor.moveToFirst())
            assertEquals(1000L, cursor.getLong(0))
            assertEquals(60, cursor.getInt(1))
            assertTrue(cursor.isNull(2))
            cursor.close()
            assertTrue(CircletMigrations.missingSteps().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test(timeout = 60_000)
    fun committedSkinTempCountsRoundTrip() = runBlocking {
        val opened = open()
        try {
            val epoch = LocalDateTime(2026, 6, 15, 12, 0).toInstant(zone).epochSeconds
            opened.data.ports.samples.commit(listOf(sample(epoch, 60, emptyList()).copy(skinTempCount = 935)), emptyList())
            val rows = opened.data.database.samples().range(epoch, epoch)
            assertEquals(935, rows.single().skinTempCount)
            opened.data.ports.samples.commit(listOf(sample(epoch + 1, 60, emptyList())), emptyList())
            val missing = opened.data.database.samples().range(epoch + 1, epoch + 1)
            assertNull(missing.single().skinTempCount)
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun storedSleepStageFollowsTheEpoch() = runBlocking {        val opened = open()
        try {
            val start = time.now() - 20.minutes
            val session = SleepSession(
                id = "nap",
                kind = SleepKind.NAP,
                start = start,
                end = time.now() + 20.minutes,
                epochs = listOf(SleepEpoch(start, SleepStage.LIGHT, 40.minutes)),
                cycles = emptyList(),
                latency = Duration.ZERO,
                efficiency = Metric.of(100, Confidence.LOW),
                wakeEvents = emptyList(),
                timeInBed = 40.minutes,
                timeAsleep = 40.minutes,
            )
            val date = time.now().toLocalDateTime(zone).date
            val day = emptyDay(date, AbsentReason.NOT_ENOUGH_DATA).copy(naps = listOf(session))
            opened.data.database.days().upsert(
                app.circlet.data.db.DaySummaryEntity(date.toString(), 1, time.now().toEpochMilliseconds(), DayCodec.encode(day)),
            )
            assertEquals(SleepStage.LIGHT, opened.data.ports.sleepStage.current())
        } finally {
            opened.close()
        }
    }

    private fun noon(date: LocalDate) = sample(LocalDateTime(date.year, date.month, date.day, 12, 0).toInstant(zone).epochSeconds, 64, emptyList())

    @Test(timeout = 60_000)
    fun healthExportRetriesSurviveReopenAndRespectPartialPermissions() = runBlocking {
        val fileName = "health-retry-${System.nanoTime()}.db"
        val date = LocalDate(2026, 6, 14)
        val client = AuditHealthClient()
        var opened = open(fileName = fileName, healthExportClient = client)
        try {
            val base = emptyDay(date, AbsentReason.NOT_ENOUGH_DATA)
            val day = base.copy(
                steps = app.circlet.core.Steps(Metric.of(50, Confidence.HIGH)),
                heart = base.heart.copy(resting = app.circlet.core.RestingHeartRate(Metric.of(60, Confidence.HIGH))),
            )
            val db = opened.data.database
            db.days().upsert(app.circlet.data.db.DaySummaryEntity(date.toString(), 1, 0, DayCodec.encode(day)))
            db.kv().put(app.circlet.data.db.KvEntity(Keys.HEALTH_ENABLED, "true"))
            db.kv().put(app.circlet.data.db.KvEntity("health_pending:$date", "7"))
            opened.data.retryHealthExports()
            assertNotNull(db.kv().get("health_pending:$date"))
            opened.close()
            opened = open(fileName = fileName, healthExportClient = client)
            client.failed = false
            opened.data.retryHealthExports()
            assertEquals(setOf(app.circlet.core.HealthKind.STEPS), client.rows.values.map { it.kind }.toSet())
            assertNotNull(opened.data.database.kv().get("health_pending:$date"))
            client.granted = app.circlet.core.HealthKind.entries.toSet()
            opened.data.retryHealthExports()
            assertNull(opened.data.database.kv().get("health_pending:$date"))
            assertTrue(client.rows.values.all { it.version == 7L })
            val count = client.rows.size
            opened.data.retryHealthExports()
            assertEquals(count, client.rows.size)
        } finally {
            opened.close()
            context.deleteDatabase(fileName)
        }
    }

    private fun sample(epoch: Long, heart: Int, rr: List<Int>) = Sample(
        epochSecond = epoch,
        heartRateBpm = heart,
        rrIntervalsMs = rr,
        gravity = GravityVector(0f, 0f, 1f),
        optical = OpticalChannels(10, 11, 12, 13),
        rawRecord = null,
    )

    private fun manual(date: LocalDate) = Activity(
        id = "manual-$date",
        source = ActivitySource.MANUAL,
        sport = Sport.YOGA,
        sportConfidence = null,
        start = LocalDateTime(date.year, date.month, date.day, 12, 0).toInstant(zone),
        end = LocalDateTime(date.year, date.month, date.day, 12, 30).toInstant(zone),
        strain = Metric.of(4.0, Confidence.LOW),
        averageHeartRateBpm = Metric.of(90, Confidence.LOW),
        maxHeartRateBpm = Metric.of(110, Confidence.LOW),
        calories = Metric.of(80, Confidence.LOW),
        zoneMinutes = ZoneMinutes.ZERO,
        heartRateRecovery = null,
    )

    @Test
    fun newPreferencesRecordsMomentsAndLoggedActivitiesSurviveStorage() = runBlocking {
        val opened = open()
        try {
            val data = opened.data
            val chosen = data.settings.settings.value.copy(
                cycleTracking = true,
                askYesterday = false,
                detectMinutes = 20,
                hiddenScores = setOf(app.circlet.core.HomeScore.RECOVERY),
                distance = app.circlet.core.DistanceUnit.MILE,
                theme = app.circlet.core.ThemeStyle.LIGHT,
                reminders = setOf(app.circlet.core.Reminder.MOVE),
                stepGoal = 9_500,
                dashboard = listOf(MetricKind.STEPS, MetricKind.HRV),
                plannerWakeMinute = 390,
                plannerGoal = app.circlet.core.SleepGoal.PERFORM,
                doubleTap = DoubleTapAction.MARK_MOMENT,
            )
            data.settings.update(chosen)
            assertEquals(chosen, app.circlet.data.repo.readSettings(data.database))

            val shelf = app.circlet.core.RecordShelf.CYCLE
            data.records.put(shelf, "2026-06-01", "1")
            data.records.put(app.circlet.core.RecordShelf.STRENGTH, "a", "x")
            assertEquals(mapOf("2026-06-01" to "1"), data.records.observe(shelf).first())
            data.records.put(shelf, "2026-06-01", null)
            assertTrue(data.records.observe(shelf).first().isEmpty())

            val now = time.now()
            val today = now.toLocalDateTime(zone).date
            data.ports.events.record(app.circlet.core.StrapEvent.DoubleTap(now))
            data.settings.update(chosen.copy(doubleTap = DoubleTapAction.STOP_ALARM))
            data.ports.events.record(app.circlet.core.StrapEvent.DoubleTap(now + 1.minutes))
            assertEquals(listOf(now), data.metrics.observeMoments(today).first())

            val logged = (data.workouts.log(Sport.YOGA, now - 60.minutes, now - 30.minutes) as Outcome.Ok).value
            assertEquals(listOf(logged.id), data.metrics.observeActivities().first().map { it.id })
            data.workouts.delete(logged.id)
            assertTrue(data.metrics.observeActivities().first().isEmpty())
            data.workouts.restore(logged)
            assertEquals(Sport.YOGA, data.metrics.observeActivities().first().single().sport)
            assertTrue(data.workouts.log(Sport.YOGA, now, now + 30.minutes) is Outcome.Err)
        } finally {
            opened.close()
        }
    }

    private suspend fun open(
        debounceMs: Long = 50,
        startPipeline: Boolean = false,
        fileName: String? = null,
        healthExportClient: app.circlet.data.health.HealthRecordClient? = null,
        sampleQuietMs: Long = debounceMs,
    ): Opened {
        val engine = FakeDayEngine()
        val database = if (fileName == null) openMemoryDatabase(context) else openNamedDatabase(context, fileName)
        val data = DataModule.open(
            context = context,
            dayEngine = engine,
            insightEngine = FakeInsights(),
            time = time,
            database = database,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            io = Dispatchers.IO,
            debounceMs = debounceMs,
            startPipeline = startPipeline,
            healthExportClient = healthExportClient,
            sampleQuietMs = sampleQuietMs,
            liveLoadEngine = FakeLiveLoad(),
        )
        data.awaitReady()
        return Opened(data, engine)
    }
}

private class AuditHealthClient : app.circlet.data.health.HealthRecordClient {
    var failed = true
    var granted = setOf(app.circlet.core.HealthKind.STEPS)
    val rows = mutableMapOf<String, app.circlet.data.health.HealthWrite>()
    override suspend fun status(enabled: Boolean) = app.circlet.core.HealthConnectStatus(true, enabled, granted)
    override suspend fun delete(kind: app.circlet.core.HealthKind, clientRecordIds: List<String>) { error("Must not delete before upsert") }
    override suspend fun insert(writes: List<app.circlet.data.health.HealthWrite>) {
        if (failed) error("provider unavailable")
        require(writes.all { it.kind in granted })
        writes.forEach { rows[it.clientRecordId] = it }
    }
}

private class Opened(val data: CircletData, val engine: FakeDayEngine) {
    fun close() = data.close()
}

private class FakeDayEngine : DayEngine {
    var version: Int = 1
    var fail: Boolean = false
    val calls = CopyOnWriteArrayList<LocalDate>()
    val histories = java.util.concurrent.ConcurrentHashMap<LocalDate, List<DaySummary>>()
    val manuals = CopyOnWriteArrayList<String>()

    override val algorithmVersion: Int get() = version

    override fun computeDay(input: DayInput): DaySummary {
        if (fail) error("engine failed")
        calls += input.date
        histories[input.date] = input.history
        manuals.clear()
        manuals += input.manualActivities.map { it.id }
        val start = LocalDateTime(input.date.year, input.date.month, input.date.day, 8, 0).toInstant(input.zone)
        val auto = Activity(
            id = "auto-${input.date}",
            source = ActivitySource.AUTO,
            sport = Sport.RUNNING,
            sportConfidence = Confidence.LOW,
            start = start,
            end = start + 1_800.seconds,
            strain = Metric.of(8.0, Confidence.MEDIUM),
            averageHeartRateBpm = Metric.of(150, Confidence.MEDIUM),
            maxHeartRateBpm = Metric.of(170, Confidence.MEDIUM),
            calories = Metric.of(200, Confidence.LOW),
            zoneMinutes = ZoneMinutes.of(0, 0, 10, 20, 0, 0),
            heartRateRecovery = null,
        )
        return emptyDay(input.date, AbsentReason.NOT_ENOUGH_DATA).copy(
            calories = Metric.of(version, Confidence.HIGH),
            activities = input.manualActivities + auto,
        )
    }
}

private class FakeInsights : InsightEngine {
    override fun halfHours(
        metric: MetricKind,
        day: DaySummary,
        history: List<DaySummary>,
        profile: Profile,
        phoneSteps: List<app.circlet.core.StepReading>,
        zone: TimeZone,
    ): List<Double?> = error("not used here")

    override fun healthspan(days: List<DaySummary>, profile: Profile, today: LocalDate): Healthspan = error("not used here")

    override fun trend(days: List<DaySummary>, metric: MetricKind): List<TrendPoint> = emptyList()

    override fun records(days: List<DaySummary>): List<PersonalRecord> = emptyList()

    override fun weeklyRecap(weekStart: LocalDate, days: List<DaySummary>): WeeklyRecap = WeeklyRecap(
        weekStart = weekStart,
        days = days,
        averageRecovery = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
        averageStrain = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
        averageSleepPerformance = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
        averageHrvMs = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
        sleepDebt = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
    )

    override fun correlations(
        days: List<DaySummary>,
        tags: List<JournalTag>,
        entries: List<JournalEntry>,
    ): List<TagCorrelation> = emptyList()

    override fun recommendedBedtime(history: List<DaySummary>, zone: TimeZone, now: Instant): Instant? = null
}

private class FakeLiveLoad : LiveLoadEngine {
    override fun load(
        heartRatesBpm: List<Int>,
        profile: Profile,
        on: LocalDate,
        anchors: LiveLoadAnchors,
    ): LiveLoad {
        if (heartRatesBpm.isEmpty()) {
            return LiveLoad(
                Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
                Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
                ZoneMinutes.ZERO,
            )
        }
        return LiveLoad(
            strain = Metric.of(heartRatesBpm.size / 600.0, Confidence.MEDIUM),
            calories = profile.weightKg?.let { Metric.of((heartRatesBpm.size / 6.0).toInt(), Confidence.LOW) }
                ?: Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
            zoneMinutes = ZoneMinutes.of(0, 0, 0, heartRatesBpm.size / 60, 0, 0),
        )
    }

    override fun zoneOf(bpm: Int, profile: Profile, on: LocalDate, anchors: LiveLoadAnchors): Int = 3
}

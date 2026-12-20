package app.circlet.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import app.circlet.core.AbsentReason
import app.circlet.core.AddedNap
import app.circlet.core.CoreError
import app.circlet.core.DayEngine
import app.circlet.core.DayInput
import app.circlet.core.DaySummary
import app.circlet.core.ManualTimeSource
import app.circlet.core.Outcome
import app.circlet.core.SleepEdit
import app.circlet.core.emptyDay
import app.circlet.data.backup.restoreSnapshot
import app.circlet.data.backup.snapshotBytes
import app.circlet.data.codec.DayCodec
import app.circlet.data.db.DaySummaryEntity
import app.circlet.data.db.CircletMigrations
import app.circlet.data.db.openMemoryDatabase
import java.io.File
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SleepEditStoreTest {
    private val zone = TimeZone.UTC
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val time = ManualTimeSource(Instant.parse("2026-06-15T12:00:00Z"), zone)
    private val date = LocalDate(2026, 6, 15)

    @Test(timeout = 60_000)
    fun migrationTwoToThreeAddsAnEmptySleepEditsTable() {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        val db = helper.writableDatabase
        try {
            CircletMigrations.MIGRATION_2_3.migrate(db)
            db.query("SELECT COUNT(*) FROM sleep_edits").use {
                assertTrue(it.moveToFirst())
                assertEquals(0, it.getInt(0))
            }
            db.execSQL("INSERT INTO sleep_edits VALUES ('2026-06-15', 100, 200, 0, '5,9')")
            db.query("SELECT start_epoch, end_epoch, deleted, rejected_naps FROM sleep_edits").use {
                assertTrue(it.moveToFirst())
                assertEquals(100L, it.getLong(0))
                assertEquals(200L, it.getLong(1))
                assertEquals(0, it.getInt(2))
                assertEquals("5,9", it.getString(3))
            }
            assertTrue(CircletMigrations.missingSteps().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test(timeout = 60_000)
    fun migrationFourToFiveKeepsEditsAndRescoresEditedNights() {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null)
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        val db = helper.writableDatabase
        try {
            CircletMigrations.MIGRATION_2_3.migrate(db)
            db.execSQL("CREATE TABLE day_summaries (date TEXT PRIMARY KEY NOT NULL, algorithmVersion INTEGER NOT NULL, computedAtMillis INTEGER NOT NULL, payload TEXT NOT NULL)")
            db.execSQL("CREATE TABLE dirty_days (date TEXT PRIMARY KEY NOT NULL, generation INTEGER NOT NULL)")
            for ((day, version) in listOf("2026-06-14" to 15, "2026-06-15" to 15, "2026-06-16" to 15, "2026-06-17" to -1)) {
                db.execSQL("INSERT INTO day_summaries VALUES ('$day', $version, 0, '')")
            }
            db.execSQL("INSERT INTO dirty_days VALUES ('2026-06-16', 3)")
            db.execSQL("INSERT INTO sleep_edits VALUES ('2026-06-15', 100, 200, 0, '5,9')")
            db.execSQL("INSERT INTO sleep_edits VALUES ('2026-06-13', NULL, NULL, 0, '7')")
            CircletMigrations.MIGRATION_4_5.migrate(db)
            db.query("SELECT rejected_naps, added_naps FROM sleep_edits WHERE date = '2026-06-15'").use {
                assertTrue(it.moveToFirst())
                assertEquals("5,9", it.getString(0))
                assertEquals("", it.getString(1))
            }
            // The edited window's date and the computed days after it are scored again; imported days are not.
            val dirty = mutableMapOf<String, Long>()
            db.query("SELECT date, generation FROM dirty_days").use { while (it.moveToNext()) dirty[it.getString(0)] = it.getLong(1) }
            assertEquals(mapOf("2026-06-15" to 1L, "2026-06-16" to 4L), dirty)
        } finally {
            db.close()
        }
    }

    @Test(timeout = 60_000)
    fun addedNapsAreStoredInOrderAndReachTheEngine() = runBlocking {
        val opened = open()
        try {
            val later = AddedNap(Instant.parse("2026-06-15T11:00:00Z"), Instant.parse("2026-06-15T11:20:00Z"))
            val earlier = AddedNap(Instant.parse("2026-06-15T09:00:00Z"), Instant.parse("2026-06-15T09:45:00Z"))
            assertTrue(opened.data.metrics.saveSleepEdit(date, SleepEdit(addedNaps = listOf(later, earlier))) is Outcome.Ok)
            assertEquals(listOf(earlier, later), opened.data.metrics.observeSleepEdit(date).first()?.addedNaps)
            assertEquals("1781514000:1781516700,1781521200:1781522400", opened.data.database.sleepEdits().get(date.toString())!!.addedNaps)

            opened.data.recomputeNow()
            assertEquals(listOf(earlier, later), opened.engine.seen.single { it.date == date }.sleepEdit?.addedNaps)

            val overlapping = SleepEdit(addedNaps = listOf(earlier, earlier))
            val refused = opened.data.metrics.saveSleepEdit(date, overlapping)
            assertTrue(refused is Outcome.Err && refused.error is CoreError.Invalid)
            val future = SleepEdit(addedNaps = listOf(AddedNap(time.now(), time.now() + 600.seconds)))
            assertTrue(opened.data.metrics.saveSleepEdit(date, future) is Outcome.Err)
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun aSavedEditReachesTheEngineAndMarksEveryDateItTouches() = runBlocking {
        val opened = open()
        try {
            val bed = Instant.parse("2026-06-14T23:00:00Z")
            val wake = Instant.parse("2026-06-15T07:00:00Z")
            val nap = Instant.parse("2026-06-15T10:30:00Z")
            val edit = SleepEdit(start = bed, end = wake, rejectedNaps = setOf(nap))
            assertTrue(opened.data.metrics.saveSleepEdit(date, edit) is Outcome.Ok)
            assertEquals(edit, opened.data.metrics.observeSleepEdit(date).first())
            assertEquals(listOf("2026-06-14", "2026-06-15"), opened.data.database.dirty().dates())

            opened.data.recomputeNow()
            assertEquals(edit, opened.engine.seen.single { it.date == date }.sleepEdit)
            assertTrue(opened.data.database.dirty().dates().isEmpty())

            val crossing = SleepEdit(start = Instant.parse("2026-06-14T23:00:00Z"), end = Instant.parse("2026-06-15T06:00:00Z"))
            assertTrue(opened.data.metrics.saveSleepEdit(LocalDate(2026, 6, 14), crossing) is Outcome.Ok)
            assertEquals(listOf("2026-06-14", "2026-06-15"), opened.data.database.dirty().dates())
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun editingAnOlderNightRecomputesLaterSleepTargets() = runBlocking {
        val opened = open()
        try {
            opened.data.database.days().upsert(
                DaySummaryEntity(
                    date.toString(),
                    opened.engine.algorithmVersion,
                    0,
                    DayCodec.encode(emptyDay(date, AbsentReason.NOT_ENOUGH_DATA)),
                ),
            )
            val earlier = date.minus(2, DateTimeUnit.DAY)
            assertTrue(opened.data.metrics.saveSleepEdit(earlier, SleepEdit(deleted = true)) is Outcome.Ok)
            assertEquals(listOf(earlier.toString(), date.toString()), opened.data.database.dirty().dates())
            opened.data.recomputeNow()
            assertEquals(listOf(earlier, date), opened.engine.seen.map { it.date })
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun aDeletedNightRoundTripsAndAnEmptyEditRestoresDetection() = runBlocking {
        val opened = open()
        try {
            val metrics = opened.data.metrics
            assertTrue(metrics.saveSleepEdit(date, SleepEdit(deleted = true)) is Outcome.Ok)
            assertEquals(SleepEdit(deleted = true), metrics.observeSleepEdit(date).first())
            assertTrue(metrics.saveSleepEdit(date, SleepEdit()) is Outcome.Ok)
            assertNull(metrics.observeSleepEdit(date).first())
            assertNull(opened.data.database.sleepEdits().get(date.toString()))
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun anUnusableWindowIsRejectedAndNothingIsStored() = runBlocking {
        val opened = open()
        try {
            val metrics = opened.data.metrics
            val bed = Instant.parse("2026-06-15T01:00:00Z")
            assertEquals(
                "Wake time has to be after bed time.",
                invalid(metrics.saveSleepEdit(date, SleepEdit(start = bed, end = bed))),
            )
            assertEquals(
                "Wake time cannot be in the future.",
                invalid(metrics.saveSleepEdit(date, SleepEdit(start = bed, end = time.now() + 1.seconds))),
            )
            assertEquals(
                "Sleep has to be shorter than 24 hours.",
                invalid(metrics.saveSleepEdit(date, SleepEdit(start = time.now() - (24 * 3600).seconds, end = time.now()))),
            )
            assertNull(opened.data.database.sleepEdits().get(date.toString()))
            assertTrue(opened.data.database.dirty().dates().isEmpty())
        } finally {
            opened.close()
        }
    }

    @Test(timeout = 60_000)
    fun editsSurviveBackupAndAnOlderSnapshotRestoresWithoutThem() = runBlocking {
        val opened = open()
        try {
            val dao = opened.data.database.sleepEdits()
            opened.data.metrics.saveSleepEdit(date, SleepEdit(deleted = true))
            val withEdits = snapshotBytes(opened.data.database, context)

            dao.delete(date.toString())
            restoreSnapshot(opened.data.database, withEdits)
            assertTrue(dao.get(date.toString())!!.deleted)

            restoreSnapshot(opened.data.database, withoutSleepEdits(withEdits))
            assertNull(dao.get(date.toString()))
        } finally {
            opened.close()
        }
    }

    private fun withoutSleepEdits(bytes: ByteArray): ByteArray {
        val file = File.createTempFile("circlet-old", ".db")
        try {
            file.writeBytes(bytes)
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use {
                it.execSQL("DROP TABLE sleep_edits")
            }
            return file.readBytes()
        } finally {
            file.delete()
        }
    }

    private fun invalid(outcome: Outcome<*>): String = ((outcome as Outcome.Err).error as CoreError.Invalid).detail

    private suspend fun open(): Opened {
        val engine = SeeingEngine()
        val data = DataModule.open(
            context = context,
            dayEngine = engine,
            insightEngine = QuietInsights(),
            time = time,
            database = openMemoryDatabase(context),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            io = Dispatchers.IO,
            debounceMs = 50,
            startPipeline = false,
        )
        data.awaitReady()
        return Opened(data, engine)
    }

    private class Opened(val data: CircletData, val engine: SeeingEngine) {
        fun close() = data.close()
    }

    private class SeeingEngine : DayEngine {
        override val algorithmVersion: Int = 1
        val seen = ArrayList<DayInput>()

        override fun computeDay(input: DayInput): DaySummary {
            seen += input
            return emptyDay(input.date, AbsentReason.NOT_ENOUGH_DATA)
        }
    }
}

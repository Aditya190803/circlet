package app.circlet.data.db

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import app.circlet.core.JournalTag

@Database(
    entities = [
        SampleEntity::class,
        RawRecordEntity::class,
        StrapEventEntity::class,
        DaySummaryEntity::class,
        ActivityEntity::class,
        JournalTagEntity::class,
        JournalEntryEntity::class,
        AlarmEntity::class,
        KvEntity::class,
        ProfileEntity::class,
        SpotCheckEntity::class,
        DirtyDayEntity::class,
        LiveWorkoutEntity::class,
        SleepEditEntity::class,
    ],
    version = CircletDatabase.VERSION,
    exportSchema = true,
)
@ConstructedBy(CircletDatabaseConstructor::class)
abstract class CircletDatabase : RoomDatabase() {
    abstract fun samples(): SampleDao
    abstract fun rawRecords(): RawRecordDao
    abstract fun strapEvents(): StrapEventDao
    abstract fun days(): DayDao
    abstract fun activities(): ActivityDao
    abstract fun journal(): JournalDao
    abstract fun alarms(): AlarmDao
    abstract fun kv(): KvDao
    abstract fun profile(): ProfileDao
    abstract fun spotChecks(): SpotCheckDao
    abstract fun dirty(): DirtyDao
    abstract fun liveWorkout(): LiveWorkoutDao
    abstract fun sleepEdits(): SleepEditDao

    companion object {
        const val VERSION = 4
        const val NAME = "circlet.db"
    }
}

// Room KSP generates the actual implementations per target.
@Suppress("KotlinNoActualForExpect")
expect object CircletDatabaseConstructor : RoomDatabaseConstructor<CircletDatabase> {
    override fun initialize(): CircletDatabase
}

internal val BUILT_IN_TAGS = listOf(
    JournalTag("alcohol", "Alcohol", builtIn = true),
    JournalTag("caffeine", "Caffeine", builtIn = true),
    JournalTag("late-meal", "Late meal", builtIn = true),
    JournalTag("stressed", "Stressed", builtIn = true),
    JournalTag("sick", "Sick", builtIn = true),
    JournalTag("travel", "Travel", builtIn = true),
    JournalTag("device-in-bed", "Device in bed", builtIn = true),
    JournalTag("hydrated", "Hydrated", builtIn = true),
)

internal expect suspend fun <R> CircletDatabase.inTransaction(block: suspend () -> R): R

internal expect suspend fun CircletDatabase.oldestUnsentHour(): Long?

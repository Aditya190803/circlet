package app.circlet.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SampleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rows: List<SampleEntity>)

    /** Primary-key range scan. [start] and [endInclusive] are epoch seconds. */
    @Query("SELECT * FROM samples WHERE epochSecond BETWEEN :start AND :endInclusive ORDER BY epochSecond")
    suspend fun range(start: Long, endInclusive: Long): List<SampleEntity>

    @Query("SELECT COUNT(*) FROM samples WHERE epochSecond BETWEEN :start AND :endInclusive")
    suspend fun count(start: Long, endInclusive: Long): Long

    @Query("DELETE FROM samples WHERE epochSecond < :cutoff")
    suspend fun deleteBefore(cutoff: Long)

    @Query("SELECT MIN(epochSecond) FROM samples")
    suspend fun earliest(): Long?

    @Query("SELECT MAX(epochSecond) FROM samples")
    suspend fun latest(): Long?
}

@Dao
interface RawRecordDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rows: List<RawRecordEntity>)

    @Query("SELECT bytes FROM raw_records WHERE epochSecond = :epochSecond")
    suspend fun bytes(epochSecond: Long): ByteArray?

    @Query("DELETE FROM raw_records WHERE epochSecond < :cutoff")
    suspend fun deleteBefore(cutoff: Long)
}

@Dao
interface StrapEventDao {
    @Insert
    suspend fun insert(row: StrapEventEntity)

    @Query("SELECT * FROM strap_events ORDER BY atMillis")
    suspend fun all(): List<StrapEventEntity>

    @Query("SELECT * FROM strap_events WHERE kind = 'double_tap' AND flag = 1 AND atMillis >= :from AND atMillis < :until ORDER BY atMillis")
    fun observeMoments(from: Long, until: Long): Flow<List<StrapEventEntity>>
}

@Dao
interface DayDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: DaySummaryEntity)

    @Query("SELECT * FROM day_summaries WHERE date = :date")
    suspend fun get(date: String): DaySummaryEntity?

    @Query("SELECT * FROM day_summaries WHERE date = :date")
    fun observe(date: String): Flow<DaySummaryEntity?>

    @Query("SELECT * FROM day_summaries WHERE date >= :fromDate AND date <= :toDate ORDER BY date")
    fun observeRange(fromDate: String, toDate: String): Flow<List<DaySummaryEntity>>

    @Query("SELECT * FROM day_summaries WHERE date >= :fromDate AND date <= :toDate ORDER BY date")
    suspend fun range(fromDate: String, toDate: String): List<DaySummaryEntity>

    @Query("SELECT * FROM day_summaries ORDER BY date")
    suspend fun all(): List<DaySummaryEntity>

    @Query("SELECT * FROM day_summaries WHERE date < :before ORDER BY date DESC LIMIT :limit")
    suspend fun latestBefore(before: String, limit: Int): List<DaySummaryEntity>

    /** When each day was last computed, without its payload. */
    @Query("SELECT date, computedAtMillis FROM day_summaries WHERE date >= :fromDate AND date <= :toDate")
    suspend fun stamps(fromDate: String, toDate: String): List<DayStamp>

    @Query("SELECT date FROM day_summaries")
    suspend fun dates(): List<String>

    /** Days computed by another algorithm version. Imported days ([imported]) are never recomputed. */
    @Query("SELECT date FROM day_summaries WHERE algorithmVersion != :current AND algorithmVersion != :imported ORDER BY date")
    suspend fun staleDates(current: Int, imported: Int): List<String>
}

@Dao
interface ActivityDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rows: List<ActivityEntity>)

    @Query("SELECT * FROM activities WHERE localDate = :date ORDER BY startMillis")
    suspend fun forDate(date: String): List<ActivityEntity>

    @Query("SELECT * FROM activities WHERE localDate = :date ORDER BY startMillis")
    fun observe(date: String): Flow<List<ActivityEntity>>

    @Query("SELECT * FROM activities WHERE localDate >= :fromDate AND localDate <= :toDate ORDER BY localDate, startMillis")
    fun observeRange(fromDate: String, toDate: String): Flow<List<ActivityEntity>>

    @Query("SELECT * FROM activities WHERE localDate >= :fromDate AND localDate <= :toDate ORDER BY startMillis")
    suspend fun range(fromDate: String, toDate: String): List<ActivityEntity>

    @Query("SELECT * FROM activities WHERE id = :id")
    suspend fun get(id: String): ActivityEntity?

    @Query("DELETE FROM activities WHERE localDate = :date AND suppressed = 0 AND userEdited = 0 AND source = 'AUTO'")
    suspend fun deleteUnlockedAutos(date: String)

    @Query("DELETE FROM activities WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM activities WHERE suppressed = 0 ORDER BY startMillis DESC")
    fun observeVisible(): Flow<List<ActivityEntity>>

    @Query("SELECT * FROM activities")
    suspend fun all(): List<ActivityEntity>
}

@Dao
interface JournalDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTag(row: JournalTagEntity)

    @Query("SELECT * FROM journal_tags ORDER BY name")
    suspend fun tags(): List<JournalTagEntity>

    @Query("SELECT * FROM journal_tags WHERE id = :id")
    suspend fun tag(id: String): JournalTagEntity?

    @Query("DELETE FROM journal_tags WHERE id = :id")
    suspend fun deleteTag(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntry(row: JournalEntryEntity)

    @Query("SELECT * FROM journal_entries WHERE date = :date")
    suspend fun entry(date: String): JournalEntryEntity?

    @Query("SELECT * FROM journal_entries WHERE date = :date")
    fun observeEntry(date: String): Flow<JournalEntryEntity?>

    @Query("SELECT date FROM journal_entries")
    fun observeDates(): Flow<List<String>>

    @Query("SELECT * FROM journal_entries")
    suspend fun entries(): List<JournalEntryEntity>
}

@Dao
interface AlarmDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: AlarmEntity)

    @Query("SELECT * FROM alarms")
    suspend fun all(): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun get(id: String): AlarmEntity?

    @Query("UPDATE alarms SET enabled = 0 WHERE id = :id")
    suspend fun disable(id: String)

    @Query("UPDATE alarms SET smartWakeMillis = :windowMillis WHERE id = :id")
    suspend fun smartWake(id: String, windowMillis: Long)

    @Query("DELETE FROM alarms WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM alarms")
    suspend fun deleteAll()
}

@Dao
interface KvDao {
    @Query("SELECT * FROM kv WHERE key LIKE :prefix || '%' ORDER BY key")
    suspend fun withPrefix(prefix: String): List<KvEntity>

    @Query("SELECT * FROM kv WHERE key LIKE :prefix || '%' ORDER BY key")
    fun observePrefix(prefix: String): Flow<List<KvEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: KvEntity)

    @Query("SELECT value FROM kv WHERE key = :key")
    suspend fun get(key: String): String?

    @Query("DELETE FROM kv WHERE key = :key")
    suspend fun delete(key: String)
}

@Dao
interface ProfileDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: ProfileEntity)

    @Query("SELECT * FROM profile WHERE id = :id")
    suspend fun get(id: Int = PROFILE_ROW): ProfileEntity?
}

@Dao
interface SpotCheckDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: SpotCheckEntity)

    @Query("SELECT * FROM spot_checks WHERE localDate = :date ORDER BY id")
    fun observe(date: String): Flow<List<SpotCheckEntity>>
}

@Dao
interface DirtyDao {
    @Query(
        "INSERT OR REPLACE INTO dirty_days(date, generation) VALUES (" +
            ":date, COALESCE((SELECT generation FROM dirty_days WHERE date = :date), 0) + 1)",
    )
    suspend fun mark(date: String)

    @Query("SELECT generation FROM dirty_days WHERE date = :date")
    suspend fun generation(date: String): Long?

    @Query("SELECT date FROM dirty_days ORDER BY date")
    suspend fun dates(): List<String>

    @Query("DELETE FROM dirty_days WHERE date = :date AND generation = :generation")
    suspend fun clear(date: String, generation: Long)
}

@Dao
interface LiveWorkoutDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: LiveWorkoutEntity)

    @Query("SELECT * FROM live_workout WHERE id = :id")
    suspend fun get(id: Int = LIVE_ROW): LiveWorkoutEntity?

    @Query("DELETE FROM live_workout WHERE id = :id")
    suspend fun clear(id: Int = LIVE_ROW)
}

@Dao
interface SleepEditDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: SleepEditEntity)

    @Query("SELECT * FROM sleep_edits WHERE date = :date")
    suspend fun get(date: String): SleepEditEntity?

    @Query("SELECT * FROM sleep_edits WHERE date = :date")
    fun observe(date: String): Flow<SleepEditEntity?>

    @Query("DELETE FROM sleep_edits WHERE date = :date")
    suspend fun delete(date: String)
}

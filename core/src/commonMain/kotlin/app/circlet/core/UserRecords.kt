package app.circlet.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** The kinds of short record the user enters that need no table of their own. */
enum class RecordShelf {
    /** Key `date/tagId`: how many, such as the coffees of a day. */
    JOURNAL_AMOUNT,

    /** Key activity id: the sets of a strength workout, as [StrengthLog] writes them. */
    STRENGTH,

    /** Key date: a day of the period. */
    CYCLE,

    /** Key sport name: epoch milliseconds of the last start. */
    RECENT_SPORT,

    /** Key sport name: a favourite. */
    FAVOURITE_SPORT,

    /** One key, `asked`: the last date the morning journal question was answered or put off. */
    MORNING_JOURNAL,

    /** Key [PlanGoal] name: the target for a week. */
    WEEKLY_PLAN,

    /** Key date: the time zone the phone moved to that day. */
    TIME_ZONE,
}

/** Short user-entered records, by shelf and key. They are part of every backup and export. */
interface UserRecords {
    fun observe(shelf: RecordShelf): Flow<Map<String, String>>

    /** Stores [value] under [key], or removes the record when it is null. */
    suspend fun put(shelf: RecordShelf, key: String, value: String?): Outcome<Unit>
}

/** [UserRecords] that last as long as the process, for demos and tests. */
class MemoryRecords : UserRecords {
    private val shelves = MutableStateFlow<Map<RecordShelf, Map<String, String>>>(emptyMap())

    override fun observe(shelf: RecordShelf): Flow<Map<String, String>> = shelves.map { it[shelf].orEmpty() }

    override suspend fun put(shelf: RecordShelf, key: String, value: String?): Outcome<Unit> {
        shelves.update { all ->
            val before = all[shelf].orEmpty()
            all + (shelf to if (value == null) before - key else before + (key to value))
        }
        return Outcome.Ok(Unit)
    }
}

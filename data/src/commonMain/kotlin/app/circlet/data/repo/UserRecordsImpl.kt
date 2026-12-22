package app.circlet.data.repo

import app.circlet.core.Outcome
import app.circlet.core.RecordShelf
import app.circlet.core.UserRecords
import app.circlet.data.db.KvEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/** Records live in the key-value table, so backups, restore and the cloud copy already cover them. */
internal class UserRecordsImpl(private val store: Store) : UserRecords {
    override fun observe(shelf: RecordShelf): Flow<Map<String, String>> = store.generation.flatMapLatest {
        store.database.kv().observePrefix(shelf.prefix())
            .map { rows -> rows.associate { it.key.removePrefix(shelf.prefix()) to it.value } }
    }.distinctUntilChanged()

    override suspend fun put(shelf: RecordShelf, key: String, value: String?): Outcome<Unit> = storage {
        store.io {
            val full = shelf.prefix() + key
            if (value == null) store.database.kv().delete(full) else store.database.kv().put(KvEntity(full, value))
        }
        Outcome.Ok(Unit)
    }

    private fun RecordShelf.prefix() = "user:${name.lowercase()}:"
}

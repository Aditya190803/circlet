package app.circlet.data.db

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.immediateTransaction
import androidx.room.migration.Migration
import androidx.room.useReaderConnection
import androidx.room.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

internal actual fun circletMigration(startVersion: Int, endVersion: Int, statements: List<String>): Migration =
    object : Migration(startVersion, endVersion) {
        override fun migrate(connection: SQLiteConnection) {
            for (sql in statements) connection.execSQL(sql)
        }
    }

internal actual suspend fun <R> CircletDatabase.inTransaction(block: suspend () -> R): R =
    useWriterConnection { transactor -> transactor.immediateTransaction { block() } }

internal actual suspend fun CircletDatabase.oldestUnsentHour(): Long? = useReaderConnection { transactor ->
    val journaled = transactor.usePrepared("SELECT 1 FROM sqlite_master WHERE type='table' AND name='cloud_hours'") { it.step() }
    if (!journaled) return@useReaderConnection null
    transactor.usePrepared("SELECT MIN(hour) FROM cloud_hours") { if (it.step() && !it.isNull(0)) it.getLong(0) else null }
}

private object SeedCallback : RoomDatabase.Callback() {
    override fun onCreate(connection: SQLiteConnection) {
        connection.prepare("INSERT INTO kv(key, value) VALUES (?, ?)").use { statement ->
            statement.bindText(1, Keys.SCHEMA)
            statement.bindText(2, SCHEMA_IDENTITY)
            statement.step()
        }
        connection.prepare("INSERT INTO kv(key, value) VALUES (?, ?)").use { statement ->
            statement.bindText(1, Keys.RAW_RETENTION)
            statement.bindText(2, "14")
            statement.step()
        }
        connection.prepare("INSERT INTO journal_tags(id, name, builtIn) VALUES (?, ?, 1)").use { statement ->
            for (tag in BUILT_IN_TAGS) {
                statement.bindText(1, tag.id)
                statement.bindText(2, tag.name)
                statement.step()
                statement.reset()
                statement.clearBindings()
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun documentsDirectory(): String {
    val url = NSFileManager.defaultManager.URLForDirectory(
        directory = NSDocumentDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )
    return requireNotNull(url?.path) { "Could not locate the iOS Documents directory" }
}

/** The on-device store in the app's Documents directory, on the bundled SQLite driver. */
internal fun openIosDatabase(path: String = "${documentsDirectory()}/${CircletDatabase.NAME}"): CircletDatabase {
    val builder = Room.databaseBuilder<CircletDatabase>(name = path)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .addCallback(SeedCallback)
    if (CircletMigrations.ALL.isNotEmpty()) {
        builder.addMigrations(*CircletMigrations.ALL.toTypedArray())
    }
    return builder.build()
}

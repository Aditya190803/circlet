package app.circlet.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase

// Android opens Room without a driver, so Room calls the SupportSQLiteDatabase overloads.
internal actual fun circletMigration(startVersion: Int, endVersion: Int, statements: List<String>): Migration =
    object : Migration(startVersion, endVersion) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (sql in statements) db.execSQL(sql)
        }
    }

internal actual suspend fun <R> CircletDatabase.inTransaction(block: suspend () -> R): R =
    withTransaction(block)

internal actual suspend fun CircletDatabase.oldestUnsentHour(): Long? {
    val sql = openHelper.writableDatabase
    val journaled = sql.query("SELECT 1 FROM sqlite_master WHERE type='table' AND name='cloud_hours'").use { it.moveToFirst() }
    if (!journaled) return null
    return sql.query("SELECT MIN(hour) FROM cloud_hours").use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
}

private object SeedCallback : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        db.compileStatement("INSERT INTO kv(key, value) VALUES (?, ?)").use { statement ->
            statement.bindString(1, Keys.SCHEMA)
            statement.bindString(2, SCHEMA_IDENTITY)
            statement.executeInsert()
        }
        db.compileStatement("INSERT INTO kv(key, value) VALUES (?, ?)").use { statement ->
            statement.bindString(1, Keys.RAW_RETENTION)
            statement.bindString(2, "14")
            statement.executeInsert()
        }
        val insert = db.compileStatement("INSERT INTO journal_tags(id, name, builtIn) VALUES (?, ?, 1)")
        for (tag in BUILT_IN_TAGS) {
            insert.bindString(1, tag.id)
            insert.bindString(2, tag.name)
            insert.executeInsert()
            insert.clearBindings()
        }
        insert.close()
    }
}

internal fun openDatabase(context: Context): CircletDatabase {
    val builder = Room.databaseBuilder(context, CircletDatabase::class.java, CircletDatabase.NAME)
        .addCallback(SeedCallback)
    if (CircletMigrations.ALL.isNotEmpty()) {
        builder.addMigrations(*CircletMigrations.ALL.toTypedArray())
    }
    return builder.build()
}

internal fun openMemoryDatabase(context: Context): CircletDatabase =
    Room.inMemoryDatabaseBuilder(context, CircletDatabase::class.java)
        .allowMainThreadQueries()
        .addCallback(SeedCallback)
        .build()

/** Named file database for tests. Production [openDatabase] still refuses main-thread queries. */
internal fun openNamedDatabase(context: Context, name: String): CircletDatabase =
    Room.databaseBuilder(context, CircletDatabase::class.java, name)
        .allowMainThreadQueries()
        .addCallback(SeedCallback)
        .build()

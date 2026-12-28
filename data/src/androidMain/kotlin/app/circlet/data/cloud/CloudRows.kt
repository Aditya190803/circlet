package app.circlet.data.cloud

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteStatement
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.json.JSONObject

internal data class CloudTable(val name: String, val columns: List<String>, val primaryKey: String) {
    fun keySql(prefix: String = ""): String = "lower(hex(CAST($prefix\"$primaryKey\" AS BLOB)))"
}

internal fun cloudTables(db: SupportSQLiteDatabase): List<CloudTable> =
    app.circlet.data.db.USER_TABLES.map { table ->
        val columns = mutableListOf<String>()
        var key: String? = null
        db.query("PRAGMA table_info(\"$table\")").use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(cursor.getColumnIndexOrThrow("name"))
                columns += name
                if (cursor.getInt(cursor.getColumnIndexOrThrow("pk")) == 1) key = name
            }
        }
        CloudTable(table, columns, checkNotNull(key) { "Cloud table has no primary key" })
    }

internal fun encodeCloudRow(cursor: Cursor, columns: List<String>): String = packCloudJson(cloudRowJson(cursor, columns))

internal fun cloudRowJson(cursor: Cursor, columns: List<String>): JSONObject {
    val json = JSONObject()
    for (column in columns) {
        val index = cursor.getColumnIndexOrThrow(column)
        val value: Any = when (cursor.getType(index)) {
            Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
            Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
            Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(index)
            Cursor.FIELD_TYPE_BLOB -> JSONObject().put("blob", Base64.getEncoder().encodeToString(cursor.getBlob(index)))
            else -> cursor.getString(index)
        }
        json.put(column, value)
    }
    return json
}

internal fun packCloudJson(json: JSONObject): String {
    val output = ByteArrayOutputStream()
    GZIPOutputStream(output).use { it.write(json.toString().toByteArray(Charsets.UTF_8)) }
    return Base64.getEncoder().encodeToString(output.toByteArray())
}

internal fun unpackCloudJson(payload: String): JSONObject {
    require(payload.length <= 2_000_000) { "Cloud record is too large." }
    val bytes = GZIPInputStream(ByteArrayInputStream(Base64.getDecoder().decode(payload))).use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= 4_000_000) { "Cloud record expands beyond its limit." }
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    }
    return JSONObject(String(bytes, Charsets.UTF_8))
}

/** [replace] false keeps a row this phone already holds; a restore never overwrites local history. */
internal fun applyCloudRow(db: SupportSQLiteDatabase, table: CloudTable, row: CloudRow, replace: Boolean = true) {
    if (row.payload == null) {
        db.execSQL("DELETE FROM \"${table.name}\" WHERE ${table.keySql()} = ?", arrayOf(row.key))
        return
    }
    val json = unpackCloudJson(row.payload)
    val columns = json.keys().asSequence().toSet()
    if (table.name == "samples" && columns == table.columns.toSet() - setOf("generation", "skinTemperatureCentiC", "bandState")) {
        json.put("generation", "GEN4").put("skinTemperatureCentiC", JSONObject.NULL).put("bandState", JSONObject.NULL)
    } else if (table.name == "raw_records" && columns == table.columns.toSet() - "archiveKey") {
        json.put("archiveKey", json.getLong("epochSecond").toString())
    } else if (table.name == "sleep_edits" && columns == table.columns.toSet() - "added_naps") {
        json.put("added_naps", "")
    }
    require(json.keys().asSequence().toSet() == table.columns.toSet()) { "Cloud data has a different schema. Update Circlet." }
    val key = cloudKey(json.get(table.primaryKey).toString())
    require(key == row.key) { "Cloud row key does not match its data." }
    applyCloudJson(db, table, json, replace)
}

/** Applies an already-decoded row without a compression/JSON roundtrip. */
internal fun applyCloudJson(db: SupportSQLiteDatabase, table: CloudTable, json: JSONObject, replace: Boolean = true) {
    val columns = json.keys().asSequence().toSet()
    if (table.name == "samples" && columns == table.columns.toSet() - setOf("generation", "skinTemperatureCentiC", "bandState")) {
        json.put("generation", "GEN4").put("skinTemperatureCentiC", JSONObject.NULL).put("bandState", JSONObject.NULL)
    } else if (table.name == "raw_records" && columns == table.columns.toSet() - "archiveKey") {
        json.put("archiveKey", json.getLong("epochSecond").toString())
    } else if (table.name == "sleep_edits" && columns == table.columns.toSet() - "added_naps") {
        json.put("added_naps", "")
    }
    require(json.keys().asSequence().toSet() == table.columns.toSet()) { "Cloud data has a different schema. Update Circlet." }
    val values = table.columns.map { column ->
        when (val value = json.get(column)) {
            JSONObject.NULL -> null
            is JSONObject -> Base64.getDecoder().decode(value.getString("blob"))
            else -> value
        }
    }
    db.execSQL(
        "INSERT OR ${if (replace) "REPLACE" else "IGNORE"} INTO \"${table.name}\" (${table.columns.joinToString { "\"$it\"" }}) VALUES (${values.joinToString { "?" }})",
        values.toTypedArray(),
    )
}

/** Creates one bound insert statement for a bundle and reuses it for every sample. */
internal fun compileCloudInsert(db: SupportSQLiteDatabase, table: CloudTable, replace: Boolean = false): SupportSQLiteStatement =
    db.compileStatement(
        "INSERT OR ${if (replace) "REPLACE" else "IGNORE"} INTO \"${table.name}\" (${table.columns.joinToString { "\"$it\"" }}) VALUES (${table.columns.joinToString { "?" }})",
    )

internal fun bindCloudJson(statement: SupportSQLiteStatement, table: CloudTable, json: JSONObject) {
    val columns = json.keys().asSequence().toSet()
    if (table.name == "samples" && columns == table.columns.toSet() - setOf("generation", "skinTemperatureCentiC", "bandState")) {
        json.put("generation", "GEN4").put("skinTemperatureCentiC", JSONObject.NULL).put("bandState", JSONObject.NULL)
    } else if (table.name == "raw_records" && columns == table.columns.toSet() - "archiveKey") {
        json.put("archiveKey", json.getLong("epochSecond").toString())
    } else if (table.name == "sleep_edits" && columns == table.columns.toSet() - "added_naps") {
        json.put("added_naps", "")
    }
    require(json.keys().asSequence().toSet() == table.columns.toSet()) { "Cloud data has a different schema. Update Circlet." }
    table.columns.forEachIndexed { index, column ->
        when (val value = json.get(column)) {
            JSONObject.NULL -> statement.bindNull(index + 1)
            is JSONObject -> statement.bindBlob(index + 1, Base64.getDecoder().decode(value.getString("blob")))
            is Number -> if (value is Double || value is Float) statement.bindDouble(index + 1, value.toDouble()) else statement.bindLong(index + 1, value.toLong())
            is Boolean -> statement.bindLong(index + 1, if (value) 1 else 0)
            else -> statement.bindString(index + 1, value.toString())
        }
    }
    statement.executeInsert()
    statement.clearBindings()
}

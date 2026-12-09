package com.romankozak.forwardappmobile.sync

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val DEFAULT_INDEX_BYTES = 32L * 1024 * 1024
private const val REVISIONS = "orientationAssessmentRevisions"
private const val ASSESSMENTS = "orientationAssessments"

data class StagedField(val leadingToken: Char, val span: WifiJsonSpan, val rowCount: Int)
data class StagedRow(val ordinal: Int, val span: WifiJsonSpan)

class WifiStagedIndex internal constructor(private val db: SQLiteDatabase, internal val baseVersion: Int?) {
    fun field(name: String): StagedField? = db.rawQuery(
        "SELECT token, first_byte, end_byte, row_count FROM fields WHERE name = ?",
        arrayOf(name),
    ).use { cursor ->
        if (!cursor.moveToFirst()) null
        else StagedField(cursor.getString(0).single(), cursor.span(1), cursor.getInt(3))
    }

    /** Keyset page of small offsets. Duplicate logical IDs retain wire order. */
    fun rows(name: String, afterOrdinal: Int = -1, limit: Int = 100, key: String? = null, descending: Boolean = false): List<StagedRow> {
        require(limit in 1..256)
        val filter = if (key == null) "" else "AND record_key = ?"
        val order = if (descending) "DESC" else "ASC"
        val args = listOfNotNull(name, afterOrdinal.toString(), key, limit.toString()).toTypedArray()
        return db.rawQuery(
            """SELECT ordinal, first_byte, end_byte FROM records
               WHERE field_id = (SELECT id FROM fields WHERE name = ?) AND ordinal > ? $filter
               ORDER BY ordinal $order LIMIT ?""",
            args,
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(StagedRow(cursor.getInt(0), cursor.span(1))) }
        }
    }
}

private fun Cursor.span(index: Int) = WifiJsonSpan(getLong(index), getLong(index + 1))

/** The caller owns the immutable spool throughout the block. Only sealed indexes reach the block. */
suspend fun <T> withWifiStagedIndex(
    spool: File,
    privateCache: File,
    maxIndexBytes: Long = DEFAULT_INDEX_BYTES,
    block: suspend (WifiStagedIndex) -> T,
): T = withPreparedWifiIndex(spool, privateCache, maxIndexBytes, null, { it }, block)

internal suspend fun <I, T> withPreparedWifiIndex(
    spool: File,
    privateCache: File,
    maxIndexBytes: Long = DEFAULT_INDEX_BYTES,
    onMeasurement: WifiMeasurementListener?,
    prepare: (WifiStagedIndex) -> I,
    block: suspend (I) -> T,
): T = withContext(Dispatchers.IO) {
    val context = currentCoroutineContext()
    withWifiIndexDirectory(privateCache, maxIndexBytes) { directory ->
        val file = File(directory, "index.db")
        var reader: SQLiteDatabase? = null
        try {
            val input = measureWifiSnapshotPhase(WifiSnapshotPhase.DECODE, onMeasurement) {
                val base = writeWifiIndex(file, spool, maxIndexBytes) { context.ensureActive() }
                context.ensureActive()
                val flags = SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
                val db = SQLiteDatabase.openDatabase(file.path, null, flags)
                reader = db
                prepare(WifiStagedIndex(db, base))
            }
            block(input)
        } finally {
            reader?.close()
        }
    }
}

private fun writeWifiIndex(file: File, spool: File, maxIndexBytes: Long, checkActive: () -> Unit): Int? {
    val params = SQLiteDatabase.OpenParams.Builder()
        .addOpenFlags(SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
        .setJournalMode("OFF")
        .build()
    SQLiteDatabase.openDatabase(file, params).use { db ->
        // There is no previously committed content to recover in this disposable database.
        check(db.rawQuery("PRAGMA journal_mode", null).use { it.moveToFirst() && it.getString(0).equals("off", true) })
        val pageSize = db.pageSize
        val cap = (maxIndexBytes / pageSize) * pageSize
        require(cap >= pageSize && db.setMaximumSize(cap) <= cap) { "SQLite staging quota unavailable" }
        db.beginTransaction()
        // SQLITE_FULL can roll back the native transaction before Android ends it.
        // use preserves the original failure if endTransaction then reports a second one.
        java.io.Closeable { db.endTransaction() }.use {
            db.execSQL("""CREATE TABLE fields (
                id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE, token TEXT NOT NULL,
                first_byte INTEGER NOT NULL, end_byte INTEGER NOT NULL, row_count INTEGER NOT NULL)""")
            db.execSQL("""CREATE TABLE records (
                field_id INTEGER NOT NULL, ordinal INTEGER NOT NULL, first_byte INTEGER NOT NULL,
                end_byte INTEGER NOT NULL, record_key TEXT, PRIMARY KEY(field_id, ordinal)) WITHOUT ROWID""")
            db.execSQL("CREATE INDEX record_keys ON records(field_id, record_key, ordinal) WHERE record_key IS NOT NULL")
            val baseVersion = buildIndex(db, spool, checkActive)
            checkActive()
            db.setTransactionSuccessful()
            return baseVersion
        }
    }
}

private fun buildIndex(db: SQLiteDatabase, spool: File, checkActive: () -> Unit): Int? {
    val fieldSql = "INSERT INTO fields(id, name, token, first_byte, end_byte, row_count) VALUES (?, ?, ?, ?, ?, ?)"
    val rowSql = "INSERT INTO records(field_id, ordinal, first_byte, end_byte, record_key) VALUES (?, ?, ?, ?, ?)"
    db.compileStatement(fieldSql).use { fields ->
        db.compileStatement(rowSql).use { rows ->
            RandomAccessFile(spool, "r").use { input ->
                var fieldId = 1L
                var rowCount = 0L
                return indexWifiEnvelope(
                    spool,
                    checkActive = checkActive,
                    onRow = { name, ordinal, span ->
                        rows.bindLong(1, fieldId)
                        rows.bindLong(2, ordinal.toLong())
                        rows.bindLong(3, span.start)
                        rows.bindLong(4, span.endExclusive)
                        val key = when (name) {
                            ASSESSMENTS -> input.recordKey(span, "orientationId")
                            REVISIONS -> input.recordKey(span, "id")
                            else -> null
                        }
                        if (key == null) rows.bindNull(5) else rows.bindString(5, key)
                        rows.executeInsert()
                        rowCount++
                    },
                    onField = { name, token, span ->
                        fields.bindLong(1, fieldId++)
                        fields.bindString(2, name)
                        fields.bindString(3, token.toString())
                        fields.bindLong(4, span.start)
                        fields.bindLong(5, span.endExclusive)
                        fields.bindLong(6, rowCount)
                        fields.executeInsert()
                        rowCount = 0
                    },
                )
            }
        }
    }
}

/** Keep duplicate keys across records. The domain validator decides their meaning during promotion. */
private fun RandomAccessFile.recordKey(span: WifiJsonSpan, name: String): String? {
    seek(span.start)
    val bytes = ByteArray(Math.toIntExact(span.endExclusive - span.start))
    readFully(bytes)
    return JsonReader(bytes.inputStream().reader(Charsets.UTF_8)).use { json ->
        if (json.peek() != JsonToken.BEGIN_OBJECT) return@use null
        var key: String? = null
        json.beginObject()
        while (json.hasNext()) {
            if (json.nextName() == name) {
                key = when (json.peek()) {
                    JsonToken.STRING, JsonToken.NUMBER -> json.nextString()
                    else -> { json.skipValue(); null }
                }
            } else json.skipValue()
        }
        json.endObject()
        key
    }
}

package com.beautifulquran.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File

/** One downloaded work, saved part by part. A part is named by its content, so it never changes. */
class TextStore(context: Context, fileName: String) {
    private val db by lazy {
        SQLiteDatabase.openOrCreateDatabase(File(context.noBackupFilesDir, fileName), null).apply {
            // Before 6 the file held a whole Content Sync copy, which cannot be told apart into parts.
            if (version < 6) {
                listOf("cached_rows", "sync_state", "reader_words").forEach { execSQL("DROP TABLE IF EXISTS $it") }
                version = 6
            }
            // `shown` is 0 for a part of a newer copy whose other parts are still to come.
            execSQL("CREATE TABLE IF NOT EXISTS parts (hash TEXT PRIMARY KEY NOT NULL, shown INTEGER NOT NULL)")
            execSQL("CREATE TABLE IF NOT EXISTS verses (part TEXT NOT NULL, verse_id INTEGER NOT NULL, payload TEXT NOT NULL)")
            execSQL("CREATE INDEX IF NOT EXISTS verses_by_id ON verses (verse_id)")
            execSQL("CREATE TABLE IF NOT EXISTS copy (id INTEGER PRIMARY KEY, updated_at_ms INTEGER NOT NULL)")
            // Reading goes on while a part is saved.
            enableWriteAheadLogging()
        }
    }

    /** When the copy was last found whole and current; null until it first is. */
    fun updatedAtMs(): Long? = db.rawQuery("SELECT updated_at_ms FROM copy", null).use { if (it.moveToFirst()) it.getLong(0) else null }

    fun parts(): Set<String> = db.rawQuery("SELECT hash FROM parts", null).use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }

    /** Payloads filed under the verses [verseIds] (1..6236), in order. */
    fun payloads(verseIds: IntRange): List<String> = db.rawQuery(
        "SELECT payload FROM verses JOIN parts ON hash = part WHERE shown = 1 AND verse_id BETWEEN ? AND ? ORDER BY verse_id",
        arrayOf("${verseIds.first}", "${verseIds.last}"),
    ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }

    /** Readable at once in a first download; while a whole copy is here, only with the rest of the newer one. */
    fun save(hash: String, rows: List<Pair<Int, String>>) = transaction {
        db.execSQL("INSERT INTO parts VALUES (?, ?)", arrayOf<Any>(hash, if (updatedAtMs() == null) 1 else 0))
        db.compileStatement("INSERT INTO verses VALUES (?, ?, ?)").use { insert ->
            rows.forEach { (verseId, payload) ->
                insert.bindString(1, hash)
                insert.bindLong(2, verseId.toLong())
                insert.bindString(3, payload)
                insert.executeInsert()
            }
        }
    }

    /** Lets go of every part not in [current]. */
    fun keepOnly(current: Set<String>) = transaction {
        (parts() - current).forEach { hash ->
            db.execSQL("DELETE FROM verses WHERE part = ?", arrayOf(hash))
            db.execSQL("DELETE FROM parts WHERE hash = ?", arrayOf(hash))
        }
    }

    /** All of [current] is here: it is what is read from now on. */
    fun finish(current: Set<String>, nowMs: Long) = transaction {
        keepOnly(current)
        db.execSQL("UPDATE parts SET shown = 1")
        db.execSQL("INSERT OR REPLACE INTO copy VALUES (1, ?)", arrayOf(nowMs))
    }

    /** Empties it, and gives the space back to the device. */
    fun clear() {
        transaction { listOf("verses", "parts", "copy").forEach { db.execSQL("DELETE FROM $it") } }
        // Only space is at stake: a reader still on the old rows can refuse it.
        runCatching { db.execSQL("VACUUM") }
    }

    private fun transaction(block: () -> Unit) {
        db.beginTransaction()
        try {
            block()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}

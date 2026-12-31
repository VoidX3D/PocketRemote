package dev.voidx3d.pocketremote

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Local-only persistence for library history. No media bytes or file contents are copied into the DB. */
class MediaLibraryDb(context: Context) : SQLiteOpenHelper(context, "pocketremote_library.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE media_history (media_uri TEXT PRIMARY KEY NOT NULL, display_name TEXT NOT NULL, mime_type TEXT, last_opened INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX media_history_opened ON media_history(last_opened DESC)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun recordOpened(uri: String, name: String, mime: String?) {
        val values = ContentValues().apply {
            put("media_uri", uri); put("display_name", name); put("mime_type", mime); put("last_opened", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("media_history", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun recent(limit: Int = 30): List<MediaHistoryEntry> {
        val result = mutableListOf<MediaHistoryEntry>()
        readableDatabase.query("media_history", arrayOf("media_uri", "display_name", "mime_type", "last_opened"), null, null, null, null, "last_opened DESC", limit.coerceIn(1, 100).toString()).use { cursor ->
            while (cursor.moveToNext()) result += MediaHistoryEntry(cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getLong(3))
        }
        return result
    }
}

data class MediaHistoryEntry(val uri: String, val name: String, val mimeType: String?, val lastOpened: Long)

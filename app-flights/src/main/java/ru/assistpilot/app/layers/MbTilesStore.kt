package ru.assistpilot.app.layers

import android.database.sqlite.SQLiteDatabase
import java.io.File

/** Чтение MBTiles через встроенный SQLite Android (read-only). */
class MbTilesStore(file: File) {
    private val db: SQLiteDatabase = SQLiteDatabase.openDatabase(
        file.absolutePath, null, SQLiteDatabase.OPEN_READONLY,
    )

    fun metadata(): Map<String, String> {
        val result = mutableMapOf<String, String>()
        db.rawQuery("SELECT name, value FROM metadata", null).use { c ->
            while (c.moveToNext()) result[c.getString(0)] = c.getString(1)
        }
        return result
    }

    fun tileCount(): Long {
        db.rawQuery("SELECT COUNT(*) FROM tiles", null).use { c ->
            return if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    fun minZoom(): Int? {
        db.rawQuery("SELECT MIN(zoom_level) FROM tiles", null).use { c ->
            return if (c.moveToFirst() && !c.isNull(0)) c.getInt(0) else null
        }
    }

    fun maxZoom(): Int? {
        db.rawQuery("SELECT MAX(zoom_level) FROM tiles", null).use { c ->
            return if (c.moveToFirst() && !c.isNull(0)) c.getInt(0) else null
        }
    }

    fun tile(zoom: Int, x: Int, y: Int): ByteArray? {
        db.rawQuery(
            "SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=?",
            arrayOf(zoom.toString(), x.toString(), y.toString()),
        ).use { c ->
            return if (c.moveToFirst()) c.getBlob(0) else null
        }
    }

    fun close() {
        try { db.close() } catch (_: Throwable) {}
    }
}

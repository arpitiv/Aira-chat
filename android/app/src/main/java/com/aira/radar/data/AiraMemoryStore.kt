package com.aira.radar.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.aira.radar.model.ContactMemory

class AiraMemoryStore(context: Context) : SQLiteOpenHelper(context, "aira_radar_memory.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE contact_memory (
                contact_key TEXT PRIMARY KEY,
                last_interest INTEGER NOT NULL,
                avg_reply_min REAL NOT NULL,
                memory_note TEXT NOT NULL,
                updated_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS contact_memory")
        onCreate(db)
    }

    fun upsert(memory: ContactMemory) {
        val values = ContentValues().apply {
            put("contact_key", memory.contactKey)
            put("last_interest", memory.lastInterest)
            put("avg_reply_min", memory.avgReplyMin)
            put("memory_note", memory.memoryNote)
            put("updated_at_ms", memory.updatedAtMs)
        }
        writableDatabase.insertWithOnConflict(
            "contact_memory",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun getByContact(contactKey: String): ContactMemory? {
        val cursor = readableDatabase.rawQuery(
            "SELECT contact_key, last_interest, avg_reply_min, memory_note, updated_at_ms FROM contact_memory WHERE contact_key = ?",
            arrayOf(contactKey)
        )
        cursor.use {
            if (it.moveToFirst()) {
                return ContactMemory(
                    contactKey = it.getString(0),
                    lastInterest = it.getInt(1),
                    avgReplyMin = it.getDouble(2),
                    memoryNote = it.getString(3),
                    updatedAtMs = it.getLong(4)
                )
            }
        }
        return null
    }

    fun getAll(): List<ContactMemory> {
        val list = mutableListOf<ContactMemory>()
        val cursor = readableDatabase.rawQuery(
            "SELECT contact_key, last_interest, avg_reply_min, memory_note, updated_at_ms FROM contact_memory ORDER BY updated_at_ms DESC LIMIT 20",
            null
        )
        cursor.use {
            while (it.moveToNext()) {
                list.add(
                    ContactMemory(
                        contactKey = it.getString(0),
                        lastInterest = it.getInt(1),
                        avgReplyMin = it.getDouble(2),
                        memoryNote = it.getString(3),
                        updatedAtMs = it.getLong(4)
                    )
                )
            }
        }
        return list
    }

    fun clearAll() {
        writableDatabase.delete("contact_memory", null, null)
    }
}

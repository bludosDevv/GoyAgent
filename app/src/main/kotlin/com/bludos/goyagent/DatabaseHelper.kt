package com.bludos.goyagent

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class ChatSession(val id: Int = 0, val title: String, val repoUrl: String)
data class ChatMessage(val id: Int = 0, val sessionId: Int, val role: String, val content: String, val executionTimeMs: Long = 0L)

class AppDatabase(context: Context) : SQLiteOpenHelper(context, "goyagent.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE sessions (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, repoUrl TEXT)")
        db.execSQL("CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT, sessionId INTEGER, role TEXT, content TEXT, executionTimeMs INTEGER DEFAULT 0)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE messages ADD COLUMN executionTimeMs INTEGER DEFAULT 0")
        }
    }

    fun insertSession(title: String, repoUrl: String): Int {
        val values = ContentValues().apply { 
            put("title", title) 
            put("repoUrl", repoUrl)
        }
        return writableDatabase.insert("sessions", null, values).toInt()
    }

    fun getAllSessions(): List<ChatSession> {
        val cursor = readableDatabase.rawQuery("SELECT * FROM sessions ORDER BY id DESC", null)
        val list = mutableListOf<ChatSession>()
        while (cursor.moveToNext()) {
            list.add(ChatSession(cursor.getInt(0), cursor.getString(1), cursor.getString(2) ?: ""))
        }
        cursor.close()
        return list
    }

    fun insertMessage(sessionId: Int, role: String, content: String, executionTimeMs: Long = 0L) {
        val values = ContentValues().apply {
            put("sessionId", sessionId)
            put("role", role)
            put("content", content)
            put("executionTimeMs", executionTimeMs)
        }
        writableDatabase.insert("messages", null, values)
    }

    fun getMessages(sessionId: Int): List<ChatMessage> {
        val cursor = readableDatabase.rawQuery("SELECT * FROM messages WHERE sessionId = ?", arrayOf(sessionId.toString()))
        val list = mutableListOf<ChatMessage>()
        while (cursor.moveToNext()) {
            list.add(ChatMessage(cursor.getInt(0), cursor.getInt(1), cursor.getString(2), cursor.getString(3), cursor.getLong(4)))
        }
        cursor.close()
        return list
    }
    
    fun deleteMessageAndSubsequent(sessionId: Int, messageId: Int) {
        val db = this.writableDatabase
        try {
            db.delete(
                "messages", 
                "session_id = ? AND id >= ?", 
                arrayOf(sessionId.toString(), messageId.toString())
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
}

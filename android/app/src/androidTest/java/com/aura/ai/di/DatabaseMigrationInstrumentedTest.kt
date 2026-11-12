package com.aura.ai.di

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.ai.data.local.T1000Database
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises the real Room migrations against disposable legacy databases on Android SQLite. */
@RunWith(AndroidJUnit4::class)
class DatabaseMigrationInstrumentedTest {
    @Test
    fun upgradesVersion1AndPreservesExistingChatHistory() = withLegacyDatabase("aura_migration_v1_test") { context, file ->
        createCoreTables(file)
        SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE).use { legacy ->
            legacy.execSQL("INSERT INTO messages(id, role, content, traceJson, createdAt) VALUES(7, 'user', 'legacy chat survives', NULL, 1234)")
            legacy.version = 1
        }

        val database = Room.databaseBuilder(context, T1000Database::class.java, file.name)
            .addMigrations(ResearchMigration1To2(), ResearchMigration2To3())
            .allowMainThreadQueries()
            .build()

        try {
            val migrated = database.openHelper.readableDatabase
            migrated.query("SELECT content FROM messages WHERE id = 7").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("legacy chat survives", cursor.getString(0))
            }
            assertTrue(tableExists(migrated, "research_goals"))
            assertTrue(tableExists(migrated, "research_reports"))
            assertTrue(columnExists(migrated, "research_reports", "reviewedAt"))
            assertTrue(indexExists(migrated, "index_research_reports_goalId"))
            assertTrue(indexExists(migrated, "index_research_reports_createdAt"))
        } finally {
            database.close()
        }
    }

    @Test
    fun upgradesVersion2AndPreservesResearchRows() = withLegacyDatabase("aura_migration_v2_test") { context, file ->
        createCoreTables(file)
        SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE).use { legacy ->
            legacy.execSQL("CREATE TABLE research_goals (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, topic TEXT NOT NULL, enabled INTEGER NOT NULL, intervalHours INTEGER NOT NULL, createdAt INTEGER NOT NULL, lastRunAt INTEGER)")
            legacy.execSQL("CREATE TABLE research_reports (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, goalId INTEGER NOT NULL, topic TEXT NOT NULL, status TEXT NOT NULL, summary TEXT NOT NULL, findings TEXT NOT NULL, sourcesJson TEXT NOT NULL, createdAt INTEGER NOT NULL, completedAt INTEGER, error TEXT, FOREIGN KEY(goalId) REFERENCES research_goals(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            legacy.execSQL("CREATE INDEX index_research_reports_goalId ON research_reports(goalId)")
            legacy.execSQL("CREATE INDEX index_research_reports_createdAt ON research_reports(createdAt)")
            legacy.execSQL("INSERT INTO research_goals(id, topic, enabled, intervalHours, createdAt, lastRunAt) VALUES(3, 'legacy goal', 1, 24, 100, NULL)")
            legacy.execSQL("INSERT INTO research_reports(id, goalId, topic, status, summary, findings, sourcesJson, createdAt, completedAt, error) VALUES(9, 3, 'legacy goal', 'complete', 'old summary', 'old finding', '[]', 101, 102, NULL)")
            legacy.version = 2
        }

        val database = Room.databaseBuilder(context, T1000Database::class.java, file.name)
            .addMigrations(ResearchMigration1To2(), ResearchMigration2To3())
            .allowMainThreadQueries()
            .build()

        try {
            val migrated = database.openHelper.writableDatabase
            migrated.query("SELECT summary, reviewedAt FROM research_reports WHERE id = 9").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("old summary", cursor.getString(0))
                assertTrue(cursor.isNull(1))
            }
            migrated.execSQL("UPDATE research_reports SET reviewedAt = 456 WHERE id = 9")
            migrated.query("SELECT reviewedAt FROM research_reports WHERE id = 9").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(456L, cursor.getLong(0))
            }
        } finally {
            database.close()
        }
    }

    private fun createCoreTables(file: java.io.File) {
        SQLiteDatabase.openOrCreateDatabase(file, null).use { legacy ->
            legacy.execSQL("CREATE TABLE memory (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, type TEXT NOT NULL, content TEXT NOT NULL, importance INTEGER NOT NULL, createdTimestamp INTEGER NOT NULL, updatedTimestamp INTEGER NOT NULL, metadata TEXT NOT NULL)")
            legacy.execSQL("CREATE TABLE skill (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, description TEXT NOT NULL, instructions TEXT NOT NULL, status TEXT NOT NULL, version TEXT NOT NULL, testCriteria TEXT NOT NULL, verificationCriteria TEXT NOT NULL, evaluationData TEXT NOT NULL, lastEvaluatedTimestamp INTEGER, createdTimestamp INTEGER NOT NULL, updatedTimestamp INTEGER NOT NULL)")
            legacy.execSQL("CREATE TABLE agent_action (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, requestId TEXT NOT NULL, tool TEXT NOT NULL, status TEXT NOT NULL, parameters TEXT NOT NULL, result TEXT, errorMessage TEXT, executionTimeMs INTEGER, createdTimestamp INTEGER NOT NULL, completedTimestamp INTEGER)")
            legacy.execSQL("CREATE TABLE task_history (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, request TEXT NOT NULL, planJson TEXT NOT NULL, outcomeJson TEXT NOT NULL, outcome TEXT NOT NULL, skillId INTEGER, startedAt INTEGER NOT NULL, finishedAt INTEGER NOT NULL)")
            legacy.execSQL("CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, role TEXT NOT NULL, content TEXT NOT NULL, traceJson TEXT, createdAt INTEGER NOT NULL)")
        }
    }

    private fun tableExists(database: androidx.sqlite.db.SupportSQLiteDatabase, table: String): Boolean =
        database.query("SELECT 1 FROM sqlite_master WHERE type='table' AND name='$table'").use { it.moveToFirst() }

    private fun columnExists(database: androidx.sqlite.db.SupportSQLiteDatabase, table: String, column: String): Boolean =
        database.query("PRAGMA table_info(`$table`)").use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            var found = false
            while (cursor.moveToNext()) if (cursor.getString(nameIndex) == column) found = true
            found
        }

    private fun indexExists(database: androidx.sqlite.db.SupportSQLiteDatabase, index: String): Boolean =
        database.query("SELECT 1 FROM sqlite_master WHERE type='index' AND name='$index'").use { it.moveToFirst() }

    private inline fun withLegacyDatabase(name: String, block: (android.content.Context, java.io.File) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        try {
            block(context, file)
        } finally {
            context.deleteDatabase(name)
        }
    }
}

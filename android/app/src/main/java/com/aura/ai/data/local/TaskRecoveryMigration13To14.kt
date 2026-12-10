package com.aura.ai.data.local

import android.database.Cursor
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Adds the resumable-task fields to `task_history`.
 *
 * Every row that already exists was written after a run ended, so it becomes `COMPLETED`. That
 * keeps old history out of the resume offer: only a run that started and never finished is
 * resumable. The columns carry defaults, so no row is rewritten and nothing is deleted.
 *
 * A column that is already present is skipped. SQLite cannot add a column twice, and Room builds
 * the current schema first in tests and on a fresh install, so an unguarded `ALTER TABLE` would
 * fail with "duplicate column name" and leave the app unable to open its own database. Room still
 * validates the complete schema afterwards.
 */
internal class TaskRecoveryMigration13To14 : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        addColumn(db, "objective", "TEXT NOT NULL DEFAULT ''")
        addColumn(db, "status", "TEXT NOT NULL DEFAULT 'COMPLETED'")
        addColumn(db, "currentStepIndex", "INTEGER NOT NULL DEFAULT -1")
        addColumn(db, "completedStepsJson", "TEXT NOT NULL DEFAULT '[]'")
        addColumn(db, "contextJson", "TEXT NOT NULL DEFAULT '[]'")
        addColumn(db, "updatedAt", "INTEGER NOT NULL DEFAULT 0")
    }

    private fun addColumn(db: SupportSQLiteDatabase, column: String, definition: String) {
        if (!hasColumn(db, column)) {
            db.execSQL("ALTER TABLE task_history ADD COLUMN $column $definition")
        }
    }

    private fun hasColumn(db: SupportSQLiteDatabase, column: String): Boolean {
        val cursor: Cursor = db.query("PRAGMA table_info(task_history)") ?: return false
        cursor.use {
            val nameIndex = it.getColumnIndex("name")
            if (nameIndex < 0) return false
            while (it.moveToNext()) {
                if (it.getString(nameIndex) == column) return true
            }
        }
        return false
    }
}

package com.aura.ai.data.local

import android.database.Cursor
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Adds provenance, confidence and lifecycle state to saved memories.
 *
 * Every existing memory becomes an ACTIVE statement the owner made. That matches how the app
 * saved memories until now (only explicit teaching and completed task summaries were stored),
 * and it keeps every row readable. The new columns have defaults, so no row is rewritten and no
 * memory is deleted.
 *
 * A column that is already present is skipped. That matters because SQLite cannot add a column
 * twice: an interrupted or partially applied upgrade must be able to finish instead of failing
 * with "duplicate column name" and leaving the app unable to open its own database. Room still
 * validates the complete schema after the migration, so a wrong type or a missing column is
 * still a hard failure.
 */
internal class MemoryProvenanceMigration12To13 : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        addColumn(db, "provenance", "TEXT NOT NULL DEFAULT 'USER_STATED'")
        addColumn(db, "confidence", "INTEGER NOT NULL DEFAULT 80")
        addColumn(db, "status", "TEXT NOT NULL DEFAULT 'ACTIVE'")
        addColumn(db, "supersededBy", "INTEGER")
        addColumn(db, "lastUsedAt", "INTEGER")
        addColumn(db, "useCount", "INTEGER NOT NULL DEFAULT 0")
        addColumn(db, "expiresAt", "INTEGER")
    }

    private fun addColumn(db: SupportSQLiteDatabase, column: String, definition: String) {
        if (!hasColumn(db, column)) {
            db.execSQL("ALTER TABLE memory ADD COLUMN $column $definition")
        }
    }

    private fun hasColumn(db: SupportSQLiteDatabase, column: String): Boolean {
        val cursor: Cursor = db.query("PRAGMA table_info(memory)") ?: return false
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

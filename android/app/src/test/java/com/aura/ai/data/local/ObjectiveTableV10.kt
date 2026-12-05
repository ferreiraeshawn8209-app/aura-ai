package com.aura.ai.data.local

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Test-only: rebuilds `autonomous_objectives` in its exact v10 shape, keeping every row.
 *
 * Room always creates the current schema, so a test that wants the real 10 → 11 migration to run
 * has to remove the `gapDerived` column first. The SQLite build Robolectric uses rejects
 * `ALTER TABLE … DROP COLUMN`, so the table is recreated explicitly and its rows are copied
 * across, exactly as [SelfDevelopmentRunMigrationTest] does for the run table.
 */
internal object ObjectiveTableV10 {
    /** The table as a v10 install has it: the 10 → 11 gap-derived column is missing. */
    const val CREATE_TABLE =
        "CREATE TABLE IF NOT EXISTS autonomous_objectives (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, parentObjectiveId INTEGER, " +
            "title TEXT NOT NULL, category TEXT NOT NULL, priority TEXT NOT NULL, " +
            "status TEXT NOT NULL, requiresOwnerApproval INTEGER NOT NULL, researchGoalId INTEGER, " +
            "sourceKey TEXT NOT NULL, evidence TEXT NOT NULL, createdAt INTEGER NOT NULL, " +
            "updatedAt INTEGER NOT NULL, completedAt INTEGER)"

    /** Every objective column before 10 → 11 added the gap-derived flag. */
    const val COLUMNS =
        "id, parentObjectiveId, title, category, priority, status, requiresOwnerApproval, " +
            "researchGoalId, sourceKey, evidence, createdAt, updatedAt, completedAt"

    fun rewind(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE autonomous_objectives RENAME TO autonomous_objectives_upgrade")
        // The indexes keep their names when the table is renamed, so they must go before the new
        // table claims those names.
        db.execSQL("DROP INDEX IF EXISTS index_autonomous_objectives_status")
        db.execSQL("DROP INDEX IF EXISTS index_autonomous_objectives_parentObjectiveId")
        db.execSQL("DROP INDEX IF EXISTS index_autonomous_objectives_sourceKey")
        db.execSQL(CREATE_TABLE)
        db.execSQL(
            "INSERT INTO autonomous_objectives ($COLUMNS) " +
                "SELECT $COLUMNS FROM autonomous_objectives_upgrade",
        )
        db.execSQL("DROP TABLE autonomous_objectives_upgrade")
        db.execSQL("CREATE INDEX index_autonomous_objectives_status ON autonomous_objectives(status)")
        db.execSQL(
            "CREATE INDEX index_autonomous_objectives_parentObjectiveId " +
                "ON autonomous_objectives(parentObjectiveId)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX index_autonomous_objectives_sourceKey " +
                "ON autonomous_objectives(sourceKey)",
        )
    }
}

package com.aura.ai.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Adds the stored gap-derived flag of an objective.
 *
 * Whether an objective came from an observed development gap used to be inferred from the
 * `sourceKey` prefix ("gap:") inside DevelopmentProposalPolicy, which made that policy depend on
 * the key format another component writes. It is now a column on the objective, so the loop guard
 * reads what was stored instead of parsing a string.
 *
 * Existing rows are backfilled from the key they were written with, in the one place that still
 * knows that format. Without this backfill an upgraded install would lose the provenance of every
 * queued gap-derived objective and could queue the same blocked work a second time.
 *
 * The `DEFAULT 0` on the `ALTER` is not redundant with the backfill: SQLite cannot add a
 * `NOT NULL` column to a table that has rows without a default, and that default is the value every
 * other row must keep. It is the same default the entity declares, and
 * `AutonomousMissionRepositoryTest` pins a brand-new install's column default and the value a row
 * written without the column gets — so the two cannot drift apart.
 */
internal class ObjectiveGapDerivedMigration10To11 : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE autonomous_objectives ADD COLUMN gapDerived INTEGER NOT NULL DEFAULT 0",
        )
        // Legacy keys only: a row written before this column existed carried its gap provenance
        // in the key. Nothing reads that prefix at runtime after this backfill.
        db.execSQL(
            "UPDATE autonomous_objectives SET gapDerived = 1 WHERE sourceKey LIKE 'gap:%'",
        )
    }
}

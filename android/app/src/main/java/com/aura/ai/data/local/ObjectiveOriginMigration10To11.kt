package com.aura.ai.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Adds the stored provenance of an objective.
 *
 * The gap provenance used to be inferred from the `sourceKey` prefix ("gap:") inside
 * DevelopmentProposalPolicy, which made that policy depend on the key format another component
 * writes. It is now a column on the objective, so the loop guard reads what was stored instead of
 * parsing a string.
 *
 * Existing rows are backfilled from the key they were written with, in the one place that still
 * knows that format. Without this backfill an upgraded install would lose the provenance of every
 * queued gap-derived objective and could queue the same blocked work a second time.
 */
internal class ObjectiveOriginMigration10To11 : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE autonomous_objectives ADD COLUMN origin TEXT NOT NULL DEFAULT 'PLANNED'",
        )
        // Legacy keys only: a row written before this column existed carried its gap provenance
        // in the key. Nothing reads that prefix at runtime after this backfill.
        db.execSQL(
            "UPDATE autonomous_objectives SET origin = 'GAP' WHERE sourceKey LIKE 'gap:%'",
        )
    }
}

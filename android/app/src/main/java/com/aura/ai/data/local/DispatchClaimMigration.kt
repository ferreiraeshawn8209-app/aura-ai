package com.aura.ai.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Adds the cross-process dispatch claim.
 *
 * Only a new table and its index are created; existing runs, missions, objectives, research and
 * activity rows are untouched, so an upgrade keeps the work already in progress.
 */
internal class WorkflowDispatchClaimMigration8To9 : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS workflow_dispatch_claims (" +
                "claimKey TEXT NOT NULL, holder TEXT NOT NULL, claimedAt INTEGER NOT NULL, " +
                "expiresAt INTEGER NOT NULL, PRIMARY KEY(claimKey))",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_workflow_dispatch_claims_expiresAt " +
                "ON workflow_dispatch_claims(expiresAt)",
        )
    }
}

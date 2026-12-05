package com.aura.ai.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Adds the stable capability key a verified run is compared on.
 *
 * The review branch embeds the objective id, so every objective gets its own branch and the
 * previous verified run could never be found by branch. The capability key is what objectives
 * developing the same capability share. Existing rows are backfilled from the branch format
 * `aura/self-dev-<objectiveId>-<capability>`, so an upgrade keeps a usable baseline instead of
 * discarding the runs it already recorded.
 */
internal class SelfDevelopmentRunMigration9To10 : Migration(9, 10) {
    private val branchFormat = Regex("^aura/self-dev-\\d+-(.+)$")

    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE self_development_runs ADD COLUMN capability TEXT NOT NULL DEFAULT ''",
        )
        db.query("SELECT id, branch FROM self_development_runs").use { rows ->
            val idIndex = rows.getColumnIndexOrThrow("id")
            val branchIndex = rows.getColumnIndexOrThrow("branch")
            while (rows.moveToNext()) {
                // The pattern requires at least one character after the objective id.
                val capability = branchFormat.find(rows.getString(branchIndex))
                    ?.groupValues
                    ?.get(1)
                    ?: continue
                db.execSQL(
                    "UPDATE self_development_runs SET capability = ? WHERE id = ?",
                    arrayOf(capability, rows.getLong(idIndex)),
                )
            }
        }
    }
}

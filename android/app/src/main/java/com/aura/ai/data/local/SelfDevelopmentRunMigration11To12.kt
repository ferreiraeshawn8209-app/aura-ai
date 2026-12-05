package com.aura.ai.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Adds the evidence of the last completed read-only inspection.
 *
 * A blocked run re-ran the whole inspection — repository metadata, the candidate branch and four
 * file reads — every time it was retried, even though the observed refs had not changed. The
 * evidence is now stored on the run: the default branch head the files were read at, the candidate
 * commit, and when the pass finished. A retry reuses it only when the pinned commit and the base
 * head still match, the evidence is young enough, and the pass actually completed every read.
 *
 * All three columns are nullable, so an upgraded database records no evidence and every retry
 * inspects as before rather than reusing something that was never observed.
 */
internal class SelfDevelopmentRunMigration11To12 : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE self_development_runs ADD COLUMN inspectionBaseCommit TEXT")
        db.execSQL("ALTER TABLE self_development_runs ADD COLUMN inspectionCommit TEXT")
        db.execSQL("ALTER TABLE self_development_runs ADD COLUMN inspectionRecordedAt INTEGER")
    }
}

package com.aura.ai.di

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aura.ai.data.local.MemoryProvenanceMigration12To13
import com.aura.ai.data.local.TaskRecoveryMigration13To14
import com.aura.ai.data.local.ObjectiveGapDerivedMigration10To11
import com.aura.ai.data.local.ObjectiveTableV10
import com.aura.ai.data.local.SelfDevelopmentRunMigration11To12
import com.aura.ai.data.local.SelfDevelopmentRunMigration9To10
import com.aura.ai.data.local.T1000Database
import com.aura.ai.data.local.WorkflowDispatchClaimMigration8To9
import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The 7 → 8 → 9 → 10 upgrade against a real SQLite file.
 *
 * `DatabaseMigrationTest` only checks the SQL text. This checks that Room accepts the result: it
 * builds the current schema with Room, rewinds `self_development_runs` to the exact v7 shape
 * (Room's own 5→6 DDL plus the 6→7 column) and sets the recorded version back to 7. Reopening then
 * runs the real migration, and Room validates every table afterwards — so a wrong column type,
 * name or nullability fails here instead of on the owner's phone.
 *
 * `ALTER TABLE … DROP COLUMN` would be simpler, but the SQLite build Robolectric uses rejects it,
 * so the v7 table is created explicitly and the existing row is copied across.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SelfDevelopmentRunMigrationTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun deleteAnyLeftover() {
        context.deleteDatabase(NAME)
    }

    @After
    fun deleteDatabase() {
        context.deleteDatabase(NAME)
    }

    @Test
    fun aVersionSevenDatabaseUpgradesWithItsRunsIntactAndUnleased() = runBlocking {
        val before = Room.databaseBuilder(context, T1000Database::class.java, NAME).build()
        before.autonomousWorkDao().insertRun(
            SelfDevelopmentRunEntity(
                objectiveId = 5,
                branch = "aura/self-dev-5-harden-memory-search",
                status = SelfDevelopmentRunStatus.BLOCKED.name,
                candidateSha = SHA,
                testResult = "5/5 passed, 0 failed, 0 skipped at abcdef123456",
                gapKind = "TESTS_FAILED",
                lastError = "The build failed: compile error",
                starts = 2,
                startedAt = 1_000,
                updatedAt = 2_000,
                finishedAt = 2_000,
            ),
        )

        before.openHelper.writableDatabase.apply {
            // The objectives table is rewound to v10 as well, so the real 10 → 11 migration is
            // what adds the origin column instead of a table that already has it.
            ObjectiveTableV10.rewind(this)
            // Rebuild the run table as v7: every column v8 has, minus the three 7 → 8 adds.
            execSQL("ALTER TABLE self_development_runs RENAME TO self_development_runs_v8")
            // The index keeps its name when the table is renamed, so it must go before the new
            // table claims that name.
            execSQL("DROP INDEX IF EXISTS index_self_development_runs_objectiveId")
            execSQL(V7_RUNS_TABLE)
            execSQL(
                "INSERT INTO self_development_runs (id, objectiveId, branch, status, candidateSha, " +
                    "testResult, buildResult, freshVerification, gapKind, lastError, starts, startedAt, " +
                    "updatedAt, finishedAt) SELECT id, objectiveId, branch, status, candidateSha, " +
                    "testResult, buildResult, freshVerification, gapKind, lastError, starts, startedAt, " +
                    "updatedAt, finishedAt FROM self_development_runs_v8",
            )
            execSQL("DROP TABLE self_development_runs_v8")
            execSQL(
                "CREATE UNIQUE INDEX index_self_development_runs_objectiveId " +
                    "ON self_development_runs(objectiveId)",
            )
            // Rewind the recorded version so the migration under test is what runs on reopen.
            version = 7
            assertEquals(7, version)
        }
        before.close()

        val upgraded = Room.databaseBuilder(context, T1000Database::class.java, NAME)
            .addMigrations(
                SelfDevelopmentRunMigration7To8(),
                WorkflowDispatchClaimMigration8To9(),
                SelfDevelopmentRunMigration9To10(),
                ObjectiveGapDerivedMigration10To11(),
                SelfDevelopmentRunMigration11To12(),
                MemoryProvenanceMigration12To13(),
                TaskRecoveryMigration13To14(),
            )
            .build()
        val dao = upgraded.autonomousWorkDao()
        val run = dao.runFor(5)

        assertNotNull(run)
        // The evidence recorded before the upgrade survives it untouched.
        assertEquals(SHA, run!!.candidateSha)
        assertEquals("5/5 passed, 0 failed, 0 skipped at abcdef123456", run.testResult)
        assertEquals("The build failed: compile error", run.lastError)
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, run.status)
        assertEquals(2, run.starts)
        // Existing rows read as unleased, which is what lets the next cycle claim them at once.
        assertNull(run.leaseOwner)
        assertNull(run.leaseUntil)
        assertNull(run.failureKind)
        assertEquals(1, dao.claimRun(run.id, "attempt-a", 10_000, 3_000))
        // 9 → 10 backfills the capability key from the review branch, so the run that was
        // recorded before the upgrade can still be a baseline.
        assertEquals("harden-memory-search", run.capability)
        // 11 → 12 adds nullable evidence columns: an upgraded run records none, so its next
        // retry inspects instead of reusing an observation that was never made.
        assertNull(run.inspectionBaseCommit)
        assertNull(run.inspectionCommit)
        assertNull(run.inspectionRecordedAt)

        upgraded.close()
    }

    private companion object {
        const val NAME = "self-development-migration-7-8.db"
        const val SHA = "abcdef1234567890abcdef1234567890abcdef12"

        /** Exactly the table a v7 install has: Room's 5→6 DDL plus the 6→7 column. */
        const val V7_RUNS_TABLE =
            "CREATE TABLE IF NOT EXISTS self_development_runs (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, objectiveId INTEGER NOT NULL, " +
                "branch TEXT NOT NULL, status TEXT NOT NULL, candidateSha TEXT, " +
                "testResult TEXT NOT NULL, buildResult TEXT NOT NULL, gapKind TEXT, " +
                "lastError TEXT NOT NULL, starts INTEGER NOT NULL, startedAt INTEGER NOT NULL, " +
                "updatedAt INTEGER NOT NULL, finishedAt INTEGER, " +
                "freshVerification INTEGER NOT NULL DEFAULT 0)"
    }
}

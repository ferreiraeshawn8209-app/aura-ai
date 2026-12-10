package com.aura.ai.autonomy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aura.ai.coding.domain.BuildResult
import com.aura.ai.coding.domain.RepositoryInfo
import com.aura.ai.coding.domain.TestResult
import com.aura.ai.coding.domain.repository.DispatchReadiness
import com.aura.ai.coding.domain.repository.ICodingRepository
import com.aura.ai.data.local.MemoryProvenanceMigration12To13
import com.aura.ai.data.local.TaskRecoveryMigration13To14
import com.aura.ai.data.local.ObjectiveGapDerivedMigration10To11
import com.aura.ai.data.local.ObjectiveTableV10
import com.aura.ai.data.local.SelfDevelopmentRunMigration11To12
import com.aura.ai.data.local.SelfDevelopmentRunMigration9To10
import com.aura.ai.data.local.T1000Database
import com.aura.ai.data.local.entity.ActivityKind
import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The capability-key baseline on the real path, across a real Room 9 → 10 upgrade.
 *
 * `SelfDevelopmentRunnerTest` proves the selection with an in-memory store; this test keeps
 * the same guarantee on a real SQLite file: a run is recorded under a v9 install (no
 * `capability` column), the real migration backfills the key, and then the actual
 * [SelfDevelopmentRunner] verifies a second objective with the same title. The durable
 * evaluation it writes must be measured against the upgraded, earlier run — not against
 * "first verified run", which is what happened when the comparison matched on the branch.
 *
 * Only the GitHub backend is faked: Room, the migration, the ledger SQL, the lease, the
 * runner's ordered steps and the evaluation are the production code paths.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CapabilityBaselineUpgradeTest {
    private val context = RuntimeEnvironment.getApplication()
    private val capability = "harden-memory-search"
    private val firstObjective = 7L
    private val secondObjective = 19L
    private val firstBranch = "aura/self-dev-7-harden-memory-search"
    private val sha = SHA

    @Before
    fun deleteAnyLeftover() {
        context.deleteDatabase(NAME)
    }

    @After
    fun deleteDatabase() {
        context.deleteDatabase(NAME)
    }

    @Test
    fun aRunRecordedUnderOneObjectiveIsTheBaselineForASecondObjectiveWithTheSameTitle() = runBlocking {
        val before = Room.databaseBuilder(context, T1000Database::class.java, NAME).build()
        val seeded = before.autonomousWorkDao().insertRun(
            SelfDevelopmentRunEntity(
                objectiveId = firstObjective,
                branch = firstBranch,
                status = SelfDevelopmentRunStatus.VERIFIED.name,
                candidateSha = sha,
                testResult = "5/5 passed, 0 failed, 0 skipped at ${sha.take(12)}",
                buildResult = "build passed in 5000 ms on ${sha.take(12)}",
                starts = 1,
                startedAt = 1_000,
                updatedAt = 2_000,
                finishedAt = 2_000,
            ),
        )
        // Rewind to the v9 shape: the run table exactly as 8 → 9 left it, without capability.
        before.openHelper.writableDatabase.apply {
            ObjectiveTableV10.rewind(this)
            execSQL("ALTER TABLE self_development_runs RENAME TO self_development_runs_v10")
            execSQL("DROP INDEX IF EXISTS index_self_development_runs_objectiveId")
            execSQL(V9_RUNS_TABLE)
            execSQL(
                "INSERT INTO self_development_runs ($V9_COLUMNS) " +
                    "SELECT $V9_COLUMNS FROM self_development_runs_v10",
            )
            execSQL("DROP TABLE self_development_runs_v10")
            execSQL(
                "CREATE UNIQUE INDEX index_self_development_runs_objectiveId " +
                    "ON self_development_runs(objectiveId)",
            )
            version = 9
            assertEquals(9, version)
        }
        before.close()

        val upgraded = Room.databaseBuilder(context, T1000Database::class.java, NAME)
            .addMigrations(
                SelfDevelopmentRunMigration9To10(),
                ObjectiveGapDerivedMigration10To11(),
                SelfDevelopmentRunMigration11To12(),
                MemoryProvenanceMigration12To13(),
                TaskRecoveryMigration13To14(),
            )
            .build()
        val dao = upgraded.autonomousWorkDao()
        val ledger = SelfDevelopmentLedger(RoomSelfDevelopmentRunStore(dao))

        try {
            // The upgrade backfilled the key from the branch, so the run recorded before the
            // upgrade can still serve as a baseline.
            assertEquals(capability, dao.runFor(firstObjective)!!.capability)

            // A second objective with the same title, but its own review branch.
            val plan = SelfDevelopmentPolicy.plan(secondObjective, "Harden memory search")
            assertTrue(plan.branch != firstBranch)
            val runner = SelfDevelopmentRunner(ledger, SelfDevelopmentWorkspace(FixedCoding))

            val outcome = runner.run(
                objectiveId = secondObjective,
                plan = plan,
                rawTarget = "acme/aura",
                ownerApproved = true,
                now = { 3_000 },
            )

            assertTrue(outcome is SelfDevelopmentRunner.Outcome.Verified)
            val decision = dao.observeRecentActivity(12).first()
                .first { it.kind == ActivityKind.DECISION.name && it.message.contains("improvement") }
            // The comparison chose the upgraded run from the other objective, not "first".
            assertTrue(decision.message.contains("'$capability'"))
            assertTrue(decision.message.contains("over run $seeded"))
            assertTrue(decision.detail.contains("Failed tests 0 -> 0"))
            assertTrue(decision.detail.contains("Build 5000 -> 100 ms (-4900)"))
        } finally {
            upgraded.close()
        }
    }

    /** The GitHub backend only; every other call in this test is production code. */
    private object FixedCoding : ICodingRepository {
        override suspend fun inspectRepository(owner: String, repo: String): Result<RepositoryInfo> =
            Result.success(RepositoryInfo(owner, repo, "https://github.com/$owner/$repo", "main"))

        override suspend fun preflightVerification(
            owner: String,
            repo: String,
            ref: String,
        ): Result<DispatchReadiness> = Result.success(
            DispatchReadiness(ref, SHA, "Unit tests", "Android build"),
        )

        override suspend fun resolveCommit(owner: String, repo: String, ref: String): Result<String> =
            Result.success(SHA)

        override suspend fun buildProject(
            owner: String,
            repo: String,
            ref: String?,
            expectedCommitSha: String?,
            freshRun: Boolean,
        ): Result<BuildResult> = Result.success(BuildResult(true, "ok", emptyList(), emptyList(), 100))

        override suspend fun runTests(
            owner: String,
            repo: String,
            ref: String?,
            expectedCommitSha: String?,
            freshRun: Boolean,
        ): Result<TestResult> = Result.success(TestResult(true, 5, 5, 0, 0, "ok", 100))

        override suspend fun readFile(owner: String, repo: String, path: String, branch: String) =
            unsupported<String>()

        override suspend fun createFile(
            owner: String,
            repo: String,
            path: String,
            content: String,
            message: String,
            branch: String,
        ) = unsupported<Boolean>()

        override suspend fun modifyFile(
            owner: String,
            repo: String,
            path: String,
            content: String,
            message: String,
            branch: String,
        ) = unsupported<Boolean>()

        override suspend fun deleteFile(
            owner: String,
            repo: String,
            path: String,
            message: String,
            branch: String,
        ) = unsupported<Boolean>()

        override suspend fun getGitStatus(owner: String, repo: String) = unsupported<String>()

        override suspend fun getGitDiff(owner: String, repo: String, ref1: String, ref2: String) =
            unsupported<String>()

        private fun <T> unsupported(): Result<T> =
            Result.failure(UnsupportedOperationException("This test fakes GitHub, not file writes."))
    }

    private companion object {
        const val NAME = "capability-baseline-9-10.db"
        const val SHA = "abcdef1234567890abcdef1234567890abcdef12"

        const val V9_COLUMNS =
            "id, objectiveId, branch, status, candidateSha, testResult, buildResult, gapKind, " +
                "lastError, starts, startedAt, updatedAt, finishedAt, freshVerification, " +
                "leaseOwner, leaseUntil, failureKind"

        /** The run table exactly as a v9 install has it: no capability column. */
        const val V9_RUNS_TABLE =
            "CREATE TABLE IF NOT EXISTS self_development_runs (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, objectiveId INTEGER NOT NULL, " +
                "branch TEXT NOT NULL, status TEXT NOT NULL, candidateSha TEXT, " +
                "testResult TEXT NOT NULL, buildResult TEXT NOT NULL, gapKind TEXT, " +
                "lastError TEXT NOT NULL, starts INTEGER NOT NULL, startedAt INTEGER NOT NULL, " +
                "updatedAt INTEGER NOT NULL, finishedAt INTEGER, " +
                "freshVerification INTEGER NOT NULL DEFAULT 0, leaseOwner TEXT, leaseUntil INTEGER, " +
                "failureKind TEXT)"
    }
}

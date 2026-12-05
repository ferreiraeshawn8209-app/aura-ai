package com.aura.ai.autonomy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ExistingWorkPolicy
import com.aura.ai.coding.domain.BuildResult
import com.aura.ai.coding.domain.GitHubApiException
import com.aura.ai.coding.domain.RepositoryInfo
import com.aura.ai.coding.domain.TestResult
import com.aura.ai.coding.domain.repository.DispatchReadiness
import com.aura.ai.coding.domain.repository.ICodingRepository
import com.aura.ai.core.security.SecureStorage
import com.aura.ai.data.local.T1000Database
import com.aura.ai.data.local.entity.AutonomousObjectiveEntity
import com.aura.ai.data.local.entity.ObjectiveCategory
import com.aura.ai.data.local.entity.ObjectivePriority
import com.aura.ai.data.local.entity.ObjectiveStatus
import com.aura.ai.data.local.entity.SelfDevelopmentRunStatus
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.research.ResearchScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The owner's actions, exercised through the real repository over a real Room database.
 *
 * The earlier gap was that these paths had no harness, so "approve runs the objective", "a retry
 * dispatches a fresh CI run", and "an objective owned by another attempt is left alone" were only
 * argued from reading the code. Here the repository is built from its production constructor with
 * a Room database, the production ledger and runner, and only GitHub replaced by a scripted
 * client, so the stored statuses and the activity log are the real ones.
 *
 * What this cannot show: WorkManager itself. `AutonomousMissionScheduler` needs an initialised
 * WorkManager, so the enqueue policy is asserted directly and its real execution remains an
 * instrumentation check.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AutonomousMissionRepositoryTest {
    private lateinit var database: T1000Database
    private lateinit var repository: AutonomousMissionRepository
    private lateinit var ledger: SelfDevelopmentLedger
    private lateinit var settings: SettingsRepository
    private lateinit var coding: ScriptedCoding

    @Before
    fun setUp() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        database = Room.inMemoryDatabaseBuilder(context, T1000Database::class.java)
            .allowMainThreadQueries()
            .build()
        coding = ScriptedCoding()
        ledger = SelfDevelopmentLedger(RoomSelfDevelopmentRunStore(database.autonomousWorkDao()))
        settings = SettingsRepository(context, mock<SecureStorage>())
        settings.setSelfDevelopmentRepository(TARGET)
        repository = AutonomousMissionRepository(
            missionDao = database.autonomousMissionDao(),
            researchDao = database.researchDao(),
            researchScheduler = ResearchScheduler(context, database.researchDao()),
            scheduler = AutonomousMissionScheduler(context),
            settings = settings,
            selfDevelopmentRunner = SelfDevelopmentRunner(ledger, SelfDevelopmentWorkspace(coding)),
            gapInspection = DevelopmentGapInspection(coding),
            ledger = ledger,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun approvingAQueuedSelfDevelopmentObjectiveRunsItAndCompletesItFromEvidence() = runBlocking {
        val id = queueObjective()

        repository.approveObjective(id)

        val objective = database.autonomousMissionDao().objective(id)
        assertNotNull(objective)
        assertEquals(ObjectiveStatus.COMPLETED.name, objective!!.status)
        // A normal approval reuses any run already recorded for the commit.
        assertEquals(false, coding.lastTestFreshRun)
        assertEquals(1, coding.testCalls)
        assertEquals(1, coding.buildCalls)
        assertEquals(SelfDevelopmentRunStatus.VERIFIED.name, database.autonomousWorkDao().runFor(id)?.status)
        // The approval and the verified result are both in the durable log.
        val activity = ledger.observeActivity(20).first()
        assertTrue(activity.any { it.message.contains("Owner approved") })
    }

    @Test
    fun anObjectiveThatDoesNotNeedApprovalIsNotStartedByTheApproveAction() = runBlocking {
        val id = queueObjective(requiresApproval = false)

        repository.approveObjective(id)

        assertEquals(ObjectiveStatus.AWAITING_APPROVAL.name, database.autonomousMissionDao().objective(id)!!.status)
        assertEquals(0, coding.testCalls)
        assertEquals(0, coding.preflightCalls)
    }

    @Test
    fun approvingAnObjectiveThatIsAlreadyActiveIsAnInvalidTransitionAndDoesNothing() = runBlocking {
        val id = queueObjective(status = ObjectiveStatus.ACTIVE.name)

        repository.approveObjective(id)

        assertEquals(ObjectiveStatus.ACTIVE.name, database.autonomousMissionDao().objective(id)!!.status)
        assertEquals(0, coding.testCalls)
    }

    @Test
    fun aRetryForABlockedRunDispatchesFreshRunsAndKeepsTheEarlierEvidence() = runBlocking {
        val id = queueObjective()
        val plan = SelfDevelopmentPolicy.plan(id, "Harden memory search")
        // The earlier attempt stopped on a failing test run.
        val claimed = ledger.claim(id, plan.branch, plan.capability, "attempt-earlier", 1_000L)
            as SelfDevelopmentLedger.Claim.Acquired
        val run = requireNotNull(ledger.pin(claimed.run, CANDIDATE, 1_000L))
        ledger.finish(
            SelfDevelopmentRunPolicy.blocked(
                run,
                "Tests could not run (GitHub temporarily unavailable).",
                gap = null,
                now = 2_000L,
            ),
        )
        database.autonomousMissionDao().updateObjectiveStatus(
            id,
            ObjectiveStatus.BLOCKED.name,
            "Blocked: Tests could not run (GitHub temporarily unavailable).",
            2_000L,
        )

        repository.retryWithFreshVerification(id)

        assertEquals(ObjectiveStatus.COMPLETED.name, database.autonomousMissionDao().objective(id)!!.status)
        // The owner asked for the same commit to run again, so nothing is reused.
        assertEquals(true, coding.lastTestFreshRun)
        assertEquals(true, coding.lastBuildFreshRun)
        // The earlier stop stays in the log: a retry adds evidence, it does not erase any.
        val activity = ledger.observeActivity(50).first()
        assertTrue(activity.any { it.message.contains("fresh CI run") })
        assertTrue(activity.any { it.message.contains("stopped without a verified result") })
    }

    @Test
    fun aRetryOnAnObjectiveThatIsNotBlockedIsIgnored() = runBlocking {
        val id = queueObjective()

        repository.retryWithFreshVerification(id)

        assertEquals(ObjectiveStatus.AWAITING_APPROVAL.name, database.autonomousMissionDao().objective(id)!!.status)
        assertEquals(0, coding.testCalls)
    }

    @Test
    fun anObjectiveOwnedByAnotherAttemptIsLeftActiveInsteadOfBeingReportedAsDone() = runBlocking {
        val id = queueObjective()
        val plan = SelfDevelopmentPolicy.plan(id, "Harden memory search")
        // Another attempt already holds the run's lease, as a second process or an overlapping
        // cycle would.
        assertTrue(
            ledger.claim(id, plan.branch, plan.capability, "attempt-other", System.currentTimeMillis())
                is SelfDevelopmentLedger.Claim.Acquired,
        )

        repository.approveObjective(id)

        val objective = database.autonomousMissionDao().objective(id)
        // In progress is not a verdict: the objective stays active for the owning attempt.
        assertEquals(ObjectiveStatus.ACTIVE.name, objective!!.status)
        assertEquals(0, coding.testCalls)
        assertEquals(SelfDevelopmentRunStatus.RUNNING.name, database.autonomousWorkDao().runFor(id)?.status)
    }

    @Test
    fun aGapDerivedObjectiveRecordsAProposalInsteadOfQueueingItsOwnGapAgain() = runBlocking {
        // This objective came from a gap its own run observed. Its candidate branch is created
        // only by the proposed change, so pinning it is expected to fail until that change is
        // implemented.
        val id = database.autonomousMissionDao().insertObjective(
            AutonomousObjectiveEntity(
                title = "Make the candidate branch verifiable: add the missing workflow",
                category = "SELF_DEVELOPMENT",
                priority = "NORMAL",
                status = ObjectiveStatus.AWAITING_APPROVAL.name,
                requiresOwnerApproval = true,
                sourceKey = "gap:unverified_candidate:aura/self-dev-3-make-the-candidate-branch-verifiable",
                // The flag a gap-derived objective is stored with; the guard reads this,
                // not the source key above.
                gapDerived = true,
            ),
        )
        coding.candidateResolves = false

        repository.approveObjective(id)

        // The stop is recorded, the plan to fix it is kept, and no second objective appears.
        assertEquals(ObjectiveStatus.BLOCKED.name, database.autonomousMissionDao().objective(id)!!.status)
        assertEquals(1, database.autonomousMissionDao().allObjectives().size)
        // The failure happened at the pin, so no test or build was dispatched.
        assertEquals(0, coding.testCalls)
        assertEquals(0, coding.buildCalls)
        assertEquals(1, coding.preflightCalls)
        val activity = ledger.observeActivity(50).first()
        assertTrue(
            activity.any { it.message.contains("Implementation proposal recorded") },
        )
        val logged = activity.joinToString("\n") { it.detail }
        assertTrue(logged.contains("has not made this change"))
        assertTrue(activity.any { it.message.contains("No new objective was queued") })
        assertFalse(activity.any { it.message.contains("Queued ") })

        // The owner can act on the plan where the objective is shown, not only in the log.
        // It is read from the dashboard flow the autonomy screen observes, keyed by the
        // blocked objective it was written for.
        val dashboard = repository.dashboard.first()
        assertTrue(dashboard.blocked.any { it.id == id })
        val proposal = requireNotNull(dashboard.blockedProposals[id]) {
            "the blocked objective has no proposal on the dashboard"
        }
        // The screen shows the plan that was recorded, not a reworded copy of it.
        val loggedProposal = activity.first {
            it.message.contains("Implementation proposal recorded")
        }.detail
        assertEquals(loggedProposal, proposal)
        assertTrue(proposal.contains("has not made this change"))
        // Every step carries the check that would prove it happened.
        assertTrue(proposal.contains(" — check: "))
    }

    @Test
    fun aRetryOfTheSameBlockedObjectiveReplaysItsProposalInsteadOfAppendingAnother() = runBlocking {
        // The same missing candidate branch is observed again, so the plan is unchanged and a
        // second identical copy of it would only grow the durable log on every retry.
        val id = database.autonomousMissionDao().insertObjective(
            AutonomousObjectiveEntity(
                title = "Make the candidate branch verifiable: add the missing workflow",
                category = "SELF_DEVELOPMENT",
                priority = "NORMAL",
                status = ObjectiveStatus.AWAITING_APPROVAL.name,
                requiresOwnerApproval = true,
                sourceKey = "gap:unverified_candidate:aura/self-dev-4-missing-workflow",
                gapDerived = true,
            ),
        )
        coding.candidateResolves = false

        repository.approveObjective(id)
        assertEquals(ObjectiveStatus.BLOCKED.name, database.autonomousMissionDao().objective(id)!!.status)
        // Each distinct observation is recorded once: the run's own stop and what the read-only
        // inspection saw are different evidence, so both plans are kept.
        val recorded = ledger.observeActivity(50).first()
            .filter { it.objectiveId == id && it.stage == SelfDevelopmentLedger.STEP_PROPOSAL }
        val recordedCount = recorded.size
        assertTrue("no proposal was recorded for the blocked objective", recordedCount > 0)

        // The owner asks for a fresh CI run, which observes exactly the same thing again.
        repository.retryWithFreshVerification(id)
        assertEquals(ObjectiveStatus.BLOCKED.name, database.autonomousMissionDao().objective(id)!!.status)

        val afterRetry = ledger.observeActivity(50).first()
            .filter { it.objectiveId == id && it.stage == SelfDevelopmentLedger.STEP_PROPOSAL }
        // Replaying the same observation must not append another identical copy of its plan.
        assertEquals(recordedCount, afterRetry.size)
        // The plan the owner is shown is still the one that was recorded for this objective.
        val dashboard = repository.dashboard.first()
        assertEquals(afterRetry.first().detail, requireNotNull(dashboard.blockedProposals[id]))
    }

    @Test
    fun aQueuedDevelopmentGapStoresItsProvenanceOnTheObjective() = runBlocking {
        val signal = DevelopmentGapPolicy.Signal(
            DevelopmentGapPolicy.SignalKind.BUILD_FAILED,
            "compileDebugKotlin failed: unresolved reference",
            "app/src/main/Foo.kt",
        )

        assertEquals(1, repository.queueDevelopmentGaps(listOf(signal)))
        val objective = database.autonomousMissionDao().allObjectives().single()

        // The classification is stored on the objective itself, so no policy parses its key.
        assertTrue(objective.gapDerived)
        // Re-observing the same gap is still deduplicated by the unique source key.
        assertEquals(0, repository.queueDevelopmentGaps(listOf(signal)))
        assertEquals(1, database.autonomousMissionDao().allObjectives().size)
    }

    @Test
    fun aBrandNewDatabaseStoresTheRightFlagForGapAndOwnerObjectives() = runBlocking {
        // This database was created by Room at the current version with no migration chain, so it
        // is the schema a fresh install gets: 3 → 4 plus 10 → 11 is never run here. A row written
        // the way code did before the gapDerived column existed must therefore keep the same
        // default the entity declares.
        assertEquals("0", columnDefault("gapDerived"))

        val withoutOrigin = database.autonomousMissionDao().insertObjective(
            AutonomousObjectiveEntity(
                title = "Harden memory search",
                category = "SELF_DEVELOPMENT",
                priority = "NORMAL",
                sourceKey = "self-dev:written-without-an-origin",
            ),
        )
        assertFalse(database.autonomousMissionDao().objective(withoutOrigin)!!.gapDerived)

        // Through the production repository, an observed gap is stored as gap-derived …
        assertEquals(
            1,
            repository.queueDevelopmentGaps(
                listOf(
                    DevelopmentGapPolicy.Signal(
                        DevelopmentGapPolicy.SignalKind.NO_TESTS,
                        "No test workflow exists on main.",
                        "docs/NEXT_STEPS.md",
                    ),
                ),
            ),
        )
        val fromGap = database.autonomousMissionDao().allObjectives()
            .single { it.sourceKey.startsWith("gap:") }
        assertTrue(fromGap.gapDerived)

        // … and an owner-authored objective is not, even though it needs approval too.
        assertTrue(
            repository.queueOwnerObjective(
                MasterMissionPolicy.Seed(
                    key = "master:owner-income-idea",
                    title = "Test one lawful income idea the evaluator rated WORTH_TESTING.",
                    category = ObjectiveCategory.INCOME,
                    priority = ObjectivePriority.NORMAL,
                    requiresApproval = true,
                ),
            ),
        )
        assertFalse(
            database.autonomousMissionDao().allObjectives()
                .single { it.sourceKey == "master:owner-income-idea" }
                .gapDerived,
        )
    }

    @Test
    fun anOwnerRequestedCycleNeverCancelsOneThatIsAlreadyRunning() {
        // APPEND_OR_REPLACE queues the owner's cycle behind the running one. REPLACE would cancel
        // it, leaving its run leased and the owner's action apparently doing nothing.
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, AutonomousMissionScheduler.IMMEDIATE_CYCLE_POLICY)
        assertFalse(AutonomousMissionScheduler.IMMEDIATE_CYCLE_POLICY == ExistingWorkPolicy.REPLACE)
    }

    /** The DDL default of one objectives column, as a fresh install actually declares it. */
    private fun columnDefault(column: String): String? =
        database.openHelper.writableDatabase
            .query("PRAGMA table_info(autonomous_objectives)")
            .use { rows ->
                val name = rows.getColumnIndexOrThrow("name")
                val defaults = rows.getColumnIndexOrThrow("dflt_value")
                while (rows.moveToNext()) {
                    if (rows.getString(name) == column) return rows.getString(defaults)
                }
                null
            }

    private suspend fun queueObjective(
        status: String = ObjectiveStatus.AWAITING_APPROVAL.name,
        requiresApproval: Boolean = true,
    ): Long {
        val id = database.autonomousMissionDao().insertObjective(
            AutonomousObjectiveEntity(
                title = "Harden memory search",
                category = "SELF_DEVELOPMENT",
                priority = "NORMAL",
                status = status,
                requiresOwnerApproval = requiresApproval,
                sourceKey = "self-dev:test-${System.nanoTime()}",
            ),
        )
        assertTrue(id > 0)
        return id
    }

    /** Scripted GitHub: a passing test run and build for the pinned commit. */
    private class ScriptedCoding : ICodingRepository {
        var testCalls = 0
        var buildCalls = 0
        /** False scripts a candidate branch that does not exist, as before its change lands. */
        var candidateResolves = true
        var preflightCalls = 0
        var lastTestFreshRun: Boolean? = null
        var lastBuildFreshRun: Boolean? = null

        override suspend fun inspectRepository(owner: String, repo: String): Result<RepositoryInfo> =
            Result.success(RepositoryInfo(owner, repo, "https://github.com/$owner/$repo", "main"))

        override suspend fun preflightVerification(
            owner: String,
            repo: String,
            ref: String,
        ): Result<DispatchReadiness> {
            preflightCalls++
            return Result.success(DispatchReadiness(ref, CANDIDATE, "Unit tests", "Android build"))
        }

        override suspend fun resolveCommit(owner: String, repo: String, ref: String): Result<String> =
            if (candidateResolves) {
                Result.success(CANDIDATE)
            } else {
                Result.failure(GitHubApiException(404, message = "Not Found"))
            }

        override suspend fun buildProject(
            owner: String,
            repo: String,
            ref: String?,
            expectedCommitSha: String?,
            freshRun: Boolean,
        ): Result<BuildResult> {
            buildCalls++
            lastBuildFreshRun = freshRun
            return Result.success(BuildResult(true, "ok", emptyList(), emptyList(), 120))
        }

        override suspend fun runTests(
            owner: String,
            repo: String,
            ref: String?,
            expectedCommitSha: String?,
            freshRun: Boolean,
        ): Result<TestResult> {
            testCalls++
            lastTestFreshRun = freshRun
            return Result.success(TestResult(true, 5, 5, 0, 0, "ok", 100))
        }

        override suspend fun readFile(owner: String, repo: String, path: String, branch: String): Result<String> =
            Result.failure(UnsupportedOperationException())

        override suspend fun createFile(owner: String, repo: String, path: String, content: String, message: String, branch: String): Result<Boolean> =
            Result.failure(UnsupportedOperationException())

        override suspend fun modifyFile(owner: String, repo: String, path: String, content: String, message: String, branch: String): Result<Boolean> =
            Result.failure(UnsupportedOperationException())

        override suspend fun deleteFile(owner: String, repo: String, path: String, message: String, branch: String): Result<Boolean> =
            Result.failure(UnsupportedOperationException())

        override suspend fun getGitStatus(owner: String, repo: String): Result<String> =
            Result.failure(UnsupportedOperationException())

        override suspend fun getGitDiff(owner: String, repo: String, ref1: String, ref2: String): Result<String> =
            Result.failure(UnsupportedOperationException())
    }

    private companion object {
        const val TARGET = "acme/app"
        const val CANDIDATE = "abcdef1234567890abcdef1234567890abcdef12"
    }
}

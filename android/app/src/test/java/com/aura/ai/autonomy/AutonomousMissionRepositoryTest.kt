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
import org.junit.Assert.assertNull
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
    fun anUnchangedPinnedCommitAndBaseReuseTheRecordedInspectionOnRetry() = runBlocking {
        // The tests fail at the pinned commit, so the run blocks after pinning and the
        // inspection reads the workspace once.
        val id = database.autonomousMissionDao().insertObjective(
            AutonomousObjectiveEntity(
                title = "Harden memory search",
                category = "SELF_DEVELOPMENT",
                priority = "NORMAL",
                status = ObjectiveStatus.AWAITING_APPROVAL.name,
                requiresOwnerApproval = true,
                sourceKey = "self-dev:inspection-reuse",
            ),
        )
        coding.failedTests = 1

        repository.approveObjective(id)
        assertEquals(ObjectiveStatus.BLOCKED.name, database.autonomousMissionDao().objective(id)!!.status)
        val run = requireNotNull(ledger.run(id))
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, run.status)
        assertEquals(CANDIDATE, run.candidateSha)
        // The first pass recorded its evidence: both refs and when it finished.
        assertEquals(CANDIDATE, run.inspectionCommit)
        assertEquals(CANDIDATE, run.inspectionBaseCommit)
        assertNotNull(run.inspectionRecordedAt)
        val reads = coding.readFileCalls
        val proposals = ledger.observeActivity(50).first()
            .count { it.objectiveId == id && it.stage == SelfDevelopmentLedger.STEP_PROPOSAL }
        assertTrue("the inspections never read a file", reads > 0)

        // The owner asks for a fresh CI run; nothing the inspection observed has changed.
        repository.retryWithFreshVerification(id)

        assertEquals(ObjectiveStatus.BLOCKED.name, database.autonomousMissionDao().objective(id)!!.status)
        // The file reads are the whole point: they were not repeated.
        assertEquals(reads, coding.readFileCalls)
        val activity = ledger.observeActivity(50).first()
        val reused = activity.first { it.message.contains("Reused the recorded read-only inspection") }
        assertTrue(reused.detail.contains("still pinned to"))
        // The first pass's audit line is history and stays; the retry appended no second one.
        assertEquals(
            1,
            activity.count { it.message.contains("Read-only inspection pass finished") },
        )
        // The same observations were replayed, so no new plan was appended.
        assertEquals(
            proposals,
            activity.count { it.objectiveId == id && it.stage == SelfDevelopmentLedger.STEP_PROPOSAL },
        )
        // Reuse replaces a read; it never verifies the run.
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, ledger.run(id)!!.status)
    }

    @Test
    fun aRetryOfARunThatStoppedBeforePinningSkipsTheFileReadsAndObservesTheBranchAgain() = runBlocking {
        // The candidate branch does not exist yet, so the run stops at the pin and never pins a
        // commit. Its inspection still completed: all four files were read at the base head.
        val id = database.autonomousMissionDao().insertObjective(
            AutonomousObjectiveEntity(
                title = "Harden memory search",
                category = "SELF_DEVELOPMENT",
                priority = "NORMAL",
                status = ObjectiveStatus.AWAITING_APPROVAL.name,
                requiresOwnerApproval = true,
                sourceKey = "self-dev:pin-blocked-reads",
            ),
        )
        coding.candidateResolves = false

        repository.approveObjective(id)

        assertEquals(ObjectiveStatus.BLOCKED.name, database.autonomousMissionDao().objective(id)!!.status)
        val first = requireNotNull(ledger.run(id))
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, first.status)
        assertNull(first.candidateSha)
        // The reads completed, so the pass recorded them even though no candidate branch existed:
        // creating that branch is what a retry has to observe again.
        assertEquals(CANDIDATE, first.inspectionBaseCommit)
        assertNull(first.inspectionCommit)
        assertNotNull(first.inspectionRecordedAt)
        val reads = coding.readFileCalls
        assertEquals(4, reads)
        val branchResolves = coding.candidateResolveCalls
        val objectives = database.autonomousMissionDao().allObjectives().size

        // The owner asks for a fresh CI run, which observes the same missing branch again.
        repository.retryWithFreshVerification(id)

        assertEquals(ObjectiveStatus.BLOCKED.name, database.autonomousMissionDao().objective(id)!!.status)
        val run = requireNotNull(ledger.run(id))
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, run.status)
        assertNull(run.candidateSha)
        // Nothing about a branch being created moves the default branch head, so the four reads
        // still describe the files and are not repeated.
        assertEquals(reads, coding.readFileCalls)
        // The candidate branch is resolved again, because creating it is what changed: once by
        // this retry's own pin attempt and once live by the reused inspection.
        assertEquals(branchResolves + 2, coding.candidateResolveCalls)
        val activity = ledger.observeActivity(50).first()
        val reused = activity.first { it.message.contains("Reused the recorded read-only inspection") }
        assertTrue(reused.detail.contains("reused its recorded read of 4 file(s)"))
        // The missing branch is observed again instead of being assumed from the earlier pass.
        assertTrue(reused.detail.contains("could not be resolved"))
        assertTrue(activity.any { it.message.contains("Observed gaps matched existing tasks") })
        assertEquals(objectives, database.autonomousMissionDao().allObjectives().size)
        // Reusing reads is not a fresh observation, so its age is not refreshed and the run stays
        // blocked rather than becoming verified.
        assertEquals(first.inspectionRecordedAt, run.inspectionRecordedAt)
    }

    @Test
    fun aRetryOfARunThatStoppedBeforePinningStillReadsWhenTheBaseHeadMoved() = runBlocking {
        val id = database.autonomousMissionDao().insertObjective(
            AutonomousObjectiveEntity(
                title = "Harden memory search",
                category = "SELF_DEVELOPMENT",
                priority = "NORMAL",
                status = ObjectiveStatus.AWAITING_APPROVAL.name,
                requiresOwnerApproval = true,
                sourceKey = "self-dev:pin-blocked-reads-moved",
            ),
        )
        coding.candidateResolves = false

        repository.approveObjective(id)
        val reads = coding.readFileCalls
        assertEquals(4, reads)

        // The default branch advanced, so the files the recorded reads saw are not the current
        // ones and the four reads must not be reused.
        coding.baseCommit = OTHER_COMMIT
        repository.retryWithFreshVerification(id)

        val run = requireNotNull(ledger.run(id))
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, run.status)
        assertEquals(reads + 4, coding.readFileCalls)
        val fresh = ledger.observeActivity(50).first()
            .first { it.message.contains("Read-only inspection pass finished") }
        assertTrue(fresh.detail.contains("the base branch head is now"))
        // The evidence now describes the head that was actually read.
        assertEquals(OTHER_COMMIT, run.inspectionBaseCommit)
    }

    @Test
    fun aChangedPinnedCommitRunsTheInspectionAgain() = runBlocking {
        val id = database.autonomousMissionDao().insertObjective(
            AutonomousObjectiveEntity(
                title = "Harden memory search",
                category = "SELF_DEVELOPMENT",
                priority = "NORMAL",
                status = ObjectiveStatus.AWAITING_APPROVAL.name,
                requiresOwnerApproval = true,
                sourceKey = "self-dev:inspection-changed-commit",
            ),
        )
        coding.failedTests = 1

        repository.approveObjective(id)
        val reads = coding.readFileCalls
        assertEquals(4, reads)

        // The run now pins a different commit than the one its evidence describes, as a
        // resumed attempt that pinned a moved branch would.
        val recorded = requireNotNull(ledger.run(id))
        assertEquals(CANDIDATE, recorded.inspectionCommit)
        coding.commit = OTHER_COMMIT
        database.autonomousWorkDao().updateRun(recorded.copy(candidateSha = OTHER_COMMIT))
        repository.retryWithFreshVerification(id)

        val run = requireNotNull(ledger.run(id))
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, run.status)
        assertEquals(OTHER_COMMIT, run.candidateSha)
        // A changed commit is a new observation: the repository was read again in full.
        assertEquals(reads + 4, coding.readFileCalls)
        val fresh = ledger.observeActivity(50).first()
            .first { it.message.contains("Read-only inspection pass finished") }
        assertTrue(fresh.detail.contains("pinned candidate commit changed"))
        // The evidence now describes the commit that was actually observed: the review branch moved
        // to OTHER_COMMIT while the default branch stayed where it was, so the pass read the same
        // files again and pinned the new candidate.
        assertEquals(OTHER_COMMIT, run.inspectionCommit)
        assertEquals(CANDIDATE, run.inspectionBaseCommit)
    }

    @Test
    fun anIncompleteInspectionRecordsNoEvidenceAndIsNeverTreatedAsVerified() = runBlocking {
        val id = database.autonomousMissionDao().insertObjective(
            AutonomousObjectiveEntity(
                title = "Harden memory search",
                category = "SELF_DEVELOPMENT",
                priority = "NORMAL",
                status = ObjectiveStatus.AWAITING_APPROVAL.name,
                requiresOwnerApproval = true,
                sourceKey = "self-dev:inspection-incomplete",
            ),
        )
        coding.failedTests = 1
        // The default branch head cannot be read, so the pass cannot prove what it observed.
        coding.baseResolves = false

        repository.approveObjective(id)
        val run = requireNotNull(ledger.run(id))
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, run.status)
        assertNull(run.inspectionBaseCommit)
        assertNull(run.inspectionCommit)
        assertNull(run.inspectionRecordedAt)
        val reads = coding.readFileCalls

        repository.retryWithFreshVerification(id)

        // Missing evidence always means a fresh pass, never a reused one.
        assertEquals(reads + 4, coding.readFileCalls)
        val after = requireNotNull(ledger.run(id))
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, after.status)
        assertNull(after.inspectionBaseCommit)
        val activity = ledger.observeActivity(50).first()
        assertTrue(activity.none { it.message.contains("Reused the recorded read-only inspection") })
        assertTrue(
            activity.any { it.message.contains("Read-only inspection pass finished") },
        )
    }

    @Test
    fun aPinnedRunWhoseBaseHeadMovedReadsTheWorkspaceAgainInsteadOfReusingIt() = runBlocking {
        val id = database.autonomousMissionDao().insertObjective(
            AutonomousObjectiveEntity(
                title = "Harden memory search",
                category = "SELF_DEVELOPMENT",
                priority = "NORMAL",
                status = ObjectiveStatus.AWAITING_APPROVAL.name,
                requiresOwnerApproval = true,
                sourceKey = "self-dev:inspection-moved-base",
            ),
        )
        coding.failedTests = 1

        repository.approveObjective(id)
        val first = requireNotNull(ledger.run(id))
        assertEquals(CANDIDATE, first.candidateSha)
        assertEquals(CANDIDATE, first.inspectionBaseCommit)
        assertEquals(CANDIDATE, first.inspectionCommit)
        assertEquals(4, coding.readFileCalls)

        // The pinned commit is unchanged, but the default branch advanced: the files the recorded
        // pass read are not the current ones, so the pinned commit alone proves nothing.
        coding.baseCommit = OTHER_COMMIT
        repository.retryWithFreshVerification(id)

        val run = requireNotNull(ledger.run(id))
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, run.status)
        // Still pinned to the same commit; that was never what decided reuse.
        assertEquals(CANDIDATE, run.candidateSha)
        assertEquals(4 + 4, coding.readFileCalls)
        val activity = ledger.observeActivity(50).first()
        assertTrue(activity.none { it.message.contains("Reused the recorded read-only inspection") })
        // Both passes are in the audit history, and the refreshed one names what changed.
        assertEquals(2, activity.count { it.message.contains("Read-only inspection pass finished") })
        val refreshed = activity.first {
            it.message.contains("Read-only inspection pass finished") &&
                it.detail.contains("the base branch head is now")
        }
        assertTrue(refreshed.detail.contains("still pinned to"))
        // The refreshed evidence describes the refs this pass actually read.
        assertEquals(OTHER_COMMIT, run.inspectionBaseCommit)
        assertEquals(CANDIDATE, run.inspectionCommit)
    }

    @Test
    fun anInspectionThatCouldNotReadAFileRecordsNoEvidenceAndIsRepeatedInFull() = runBlocking {
        val id = database.autonomousMissionDao().insertObjective(
            AutonomousObjectiveEntity(
                title = "Harden memory search",
                category = "SELF_DEVELOPMENT",
                priority = "NORMAL",
                status = ObjectiveStatus.AWAITING_APPROVAL.name,
                requiresOwnerApproval = true,
                sourceKey = "self-dev:inspection-unreadable",
            ),
        )
        coding.failedTests = 1
        // One of the four inspection files cannot be read, so the pass cannot prove what it holds.
        coding.unreadablePath = "TODO.md"

        repository.approveObjective(id)
        val first = requireNotNull(ledger.run(id))
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, first.status)
        // A marker may be in the file that was not read, so a partial pass records no evidence.
        assertNull(first.inspectionBaseCommit)
        assertNull(first.inspectionCommit)
        assertNull(first.inspectionRecordedAt)
        assertEquals(4, coding.readFileCalls)
        val partial = ledger.observeActivity(50).first()
            .first { it.message.contains("Read-only inspection pass finished") }
        assertTrue(partial.detail.contains("not readable: TODO.md"))

        // The file reads again: with no evidence recorded, the retry has nothing to reuse.
        coding.unreadablePath = null
        repository.retryWithFreshVerification(id)

        val run = requireNotNull(ledger.run(id))
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, run.status)
        assertEquals(4 + 4, coding.readFileCalls)
        val activity = ledger.observeActivity(50).first()
        assertTrue(activity.none { it.message.contains("Reused the recorded read-only inspection") })
        // Only the completed pass becomes evidence, and it describes the refs it read.
        assertEquals(CANDIDATE, run.inspectionBaseCommit)
        assertEquals(CANDIDATE, run.inspectionCommit)
        assertNotNull(run.inspectionRecordedAt)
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
        /** The commit the review branch resolves to; changed to script a moved branch. */
        var commit = CANDIDATE
        /**
         * The default branch head the inspection reads. Kept separate from [commit] so a test can
         * move the default branch without moving the review branch: reuse is decided from what the
         * recorded pass read there, not from the candidate branch alone.
         */
        var baseCommit = CANDIDATE
        /** False scripts a default branch head that cannot be read for the inspection. */
        var baseResolves = true
        /** One inspection path that cannot be read, which makes its pass incomplete. */
        var unreadablePath: String? = null
        /** How many of the scripted test run's tests fail. */
        var failedTests = 0
        /** Counters the inspection's remote reads are asserted against. */
        var inspectRepositoryCalls = 0
        var resolveCalls = 0
        /** How many times the review branch itself was resolved, never the default branch. */
        var candidateResolveCalls = 0
        var readFileCalls = 0

        override suspend fun inspectRepository(owner: String, repo: String): Result<RepositoryInfo> {
            inspectRepositoryCalls++
            return Result.success(
                RepositoryInfo(owner, repo, "https://github.com/$owner/$repo", "main"),
            )
        }

        override suspend fun preflightVerification(
            owner: String,
            repo: String,
            ref: String,
        ): Result<DispatchReadiness> {
            preflightCalls++
            return Result.success(DispatchReadiness(ref, CANDIDATE, "Unit tests", "Android build"))
        }

        override suspend fun resolveCommit(owner: String, repo: String, ref: String): Result<String> {
            resolveCalls++
            if (ref != "main") candidateResolveCalls++
            // The default branch head is read separately from the review branch, so a test can
            // script one resolving while the other is unreadable or moved. A missing review
            // branch does not make the default branch unreadable.
            if (ref == "main") {
                return if (baseResolves) {
                    Result.success(baseCommit)
                } else {
                    Result.failure(GitHubApiException(404, message = "Not Found"))
                }
            }
            return if (candidateResolves) {
                Result.success(commit)
            } else {
                Result.failure(GitHubApiException(404, message = "Not Found"))
            }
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
            return if (failedTests > 0) {
                Result.success(
                    TestResult(
                        success = false,
                        totalTests = 5,
                        passedTests = 5 - failedTests,
                        failedTests = failedTests,
                        skippedTests = 0,
                        output = "$failedTests test(s) failed",
                        durationMs = 100,
                    ),
                )
            } else {
                Result.success(TestResult(true, 5, 5, 0, 0, "ok", 100))
            }
        }

        /**
         * Every inspection path is readable and carries no marker, so a completed pass records
         * usable evidence without inventing work. The path is deliberately not echoed into the
         * content: `docs/TODO.md` would itself match the marker pattern.
         */
        override suspend fun readFile(owner: String, repo: String, path: String, branch: String): Result<String> {
            readFileCalls++
            if (path == unreadablePath) {
                return Result.failure(GitHubApiException(404, message = "Not Found"))
            }
            return Result.success("No marker in the scripted workspace.\n")
        }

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
        const val OTHER_COMMIT = "2222222222222222222222222222222222222222"
    }
}

package com.aura.ai.autonomy

import com.aura.ai.coding.domain.BuildResult
import com.aura.ai.coding.domain.FailureClass
import com.aura.ai.coding.domain.GitHubApiException
import com.aura.ai.coding.domain.RepositoryInfo
import com.aura.ai.coding.domain.TestResult
import com.aura.ai.coding.domain.repository.DispatchReadiness
import com.aura.ai.coding.domain.repository.ICodingRepository
import com.aura.ai.data.local.entity.ActivityKind
import com.aura.ai.data.local.entity.AutonomousActivityEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SelfDevelopmentRunnerTest {
    private val start = 50_000_000L
    private val objectiveId = 7L
    private val plan = SelfDevelopmentPolicy.plan(objectiveId = objectiveId, title = "Improve memory recall")
    private val candidateCommit = "abcdef1234567890abcdef1234567890abcdef12"

    /** A restart can only take over once the dead attempt's lease has expired. */
    private val afterLease = start + SelfDevelopmentRunPolicy.LEASE_MS + 1

    private fun runner(store: MemoryRunStore, coding: ICodingRepository) =
        SelfDevelopmentRunner(SelfDevelopmentLedger(store), SelfDevelopmentWorkspace(coding))

    @Test
    fun aRunKilledMidwayResumesAtThePinnedCommitInsteadOfRePinningAndReTestingBlindly() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(killsDuringTests = 1)
        val runner = runner(store, coding)
        var clock = start

        // The process dies during the test step: no test result is ever recorded for it.
        try {
            runner.run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { clock })
            fail("Expected the simulated process death to escape the run.")
        } catch (death: CancellationException) {
            // Expected: a killed worker leaves the checkpointed run unfinished.
        }

        val killed = store.runs.single()
        assertEquals(SelfDevelopmentRunStatus.RUNNING.name, killed.status)
        assertEquals(candidateCommit, killed.candidateSha)
        assertEquals("", killed.testResult)
        assertEquals("", killed.buildResult)
        assertNull(killed.finishedAt)
        assertEquals(1, killed.starts)
        assertEquals(1, coding.testCalls)

        // The dead attempt's lease is still held; once it expires the run is recovered, not lost.
        clock = afterLease
        val resumed = runner.run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { clock })

        val verified = resumed as SelfDevelopmentRunner.Outcome.Verified
        assertTrue(verified.evidence.contains(candidateCommit.take(12)))
        // The pin was stored before the kill, so it is reused rather than resolved again.
        assertEquals(1, coding.resolveCommitCalls)
        assertEquals(2, coding.testCalls)
        assertEquals(1, coding.buildCalls)
        assertEquals(candidateCommit, coding.lastTestSha)
        assertEquals(SelfDevelopmentRunStatus.VERIFIED.name, store.runs.single().status)
        assertEquals(2, store.runs.single().starts)
        assertTrue(store.log.count { it.kind == ActivityKind.RECOVERY.name } == 1)
        assertTrue(store.log.any { it.detail.contains(candidateCommit) })
    }

    @Test
    fun aVerifiedRunIsMeasuredAgainstThePreviousVerifiedRunOnTheSameCapability() = runBlocking {
        val store = MemoryRunStore()
        // The branch's earlier verified run: 2 failing tests and a slower build.
        store.seed(
            SelfDevelopmentRunPolicy.verified(
                SelfDevelopmentRunPolicy.withBuild(
                    SelfDevelopmentRunPolicy.withTests(
                        SelfDevelopmentRunPolicy.withCandidate(
                            SelfDevelopmentRunPolicy.begin(
                                objectiveId = 3,
                                // A different objective, so a different review branch, but the
                                // same capability: it must still be found as the baseline.
                                branch = "aura/self-dev-3-${plan.capability}",
                                capability = plan.capability,
                                now = start - 60_000,
                            ),
                            candidateCommit,
                        ),
                        "5/5 passed, 2 failed, 0 skipped at ${candidateCommit.take(12)}",
                        start - 50_000,
                    ),
                    "build passed in 1450 ms on ${candidateCommit.take(12)}",
                    start - 40_000,
                ),
                start - 30_000,
            ),
        )
        val coding = ScriptedCoding(
            testOutcome = Result.success(TestResult(true, 5, 5, 0, 0, "ok", 100)),
            buildOutcome = Result.success(BuildResult(true, "ok", emptyList(), emptyList(), 900)),
        )

        val outcome = runner(store, coding).run(
            objectiveId,
            plan,
            "aura/aura",
            ownerApproved = true,
            now = { start },
        )

        assertTrue(outcome is SelfDevelopmentRunner.Outcome.Verified)
        val evaluation = store.log.last {
            it.kind == ActivityKind.DECISION.name && it.message.contains("improvement")
        }
        // The comparison names the branch's earlier verified run, not the one that just finished.
        assertTrue(evaluation.message.contains("Measured improvement on '${plan.capability}' over run "))
        assertTrue(evaluation.detail.contains("Failed tests 2 -> 0"))
        assertTrue(evaluation.detail.contains("1450"))
        assertTrue(evaluation.detail.contains("900"))
    }

    @Test
    fun aVerifiedRunIsReplayedFromItsRecordWithoutAnyFurtherWork() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding()
        val runner = runner(store, coding)

        val first = runner.run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })
        val inspectCalls = coding.inspectCalls
        val testCalls = coding.testCalls
        val buildCalls = coding.buildCalls

        // A process that died between "verified" and the objective update must not repeat the run.
        val replay = runner.run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start + 1 })

        assertTrue(first is SelfDevelopmentRunner.Outcome.Verified)
        assertTrue(replay is SelfDevelopmentRunner.Outcome.Verified)
        assertEquals(
            (first as SelfDevelopmentRunner.Outcome.Verified).evidence,
            (replay as SelfDevelopmentRunner.Outcome.Verified).evidence,
        )
        assertEquals(inspectCalls, coding.inspectCalls)
        assertEquals(testCalls, coding.testCalls)
        assertEquals(buildCalls, coding.buildCalls)
    }

    @Test
    fun aBlockedRunIsReplayedWithItsReasonAndGap() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(
            testOutcome = Result.success(TestResult(false, 5, 3, 2, 0, "2 failures", 100)),
        )
        val runner = runner(store, coding)

        val first = runner.run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })
        val testCalls = coding.testCalls
        val replay = runner.run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start + 1 })

        val blocked = first as SelfDevelopmentRunner.Outcome.Blocked
        assertEquals(DevelopmentGapPolicy.SignalKind.TESTS_FAILED, blocked.gap)
        assertTrue(blocked.reason.contains("2 test(s) failed"))
        assertEquals(blocked.reason, (replay as SelfDevelopmentRunner.Outcome.Blocked).reason)
        assertEquals(DevelopmentGapPolicy.SignalKind.TESTS_FAILED, replay.gap)
        assertEquals(testCalls, coding.testCalls)
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, store.runs.single().status)
    }

    @Test
    fun repeatedStartsWithoutProgressBlockInsteadOfRestartingForever() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(killsDuringTests = Int.MAX_VALUE)
        val runner = runner(store, coding)
        var clock = start

        repeat(SelfDevelopmentRunPolicy.MAX_STARTS) {
            try {
                runner.run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { clock })
                fail("Expected this start to die mid-test.")
            } catch (death: CancellationException) {
                // Expected: every start is killed before it can record a test result.
            }
            // Each new attempt can only take over once the previous attempt's lease expired.
            clock += SelfDevelopmentRunPolicy.LEASE_MS + 1
        }

        assertEquals(3, store.runs.single().starts)
        assertEquals(3, coding.testCalls)

        val after = runner.run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { clock })

        val blocked = after as SelfDevelopmentRunner.Outcome.Blocked
        assertTrue(blocked.reason.contains("started 3 time(s) without finishing"))
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, store.runs.single().status)
        // Blocked is terminal: no further test dispatch was made.
        assertEquals(3, coding.testCalls)
    }

    @Test
    fun aFailingTestRunReportsTheRealGapItObserved() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(
            testOutcome = Result.success(TestResult(false, 5, 3, 2, 0, "2 failures", 100)),
        )

        val outcome = runner(store, coding).run(
            objectiveId,
            plan,
            "aura/aura",
            ownerApproved = true,
            now = { start },
        )

        val blocked = outcome as SelfDevelopmentRunner.Outcome.Blocked
        assertEquals(DevelopmentGapPolicy.SignalKind.TESTS_FAILED, blocked.gap)
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, store.runs.single().status)
        // Nothing about the code was recorded as a pass, and the build was never dispatched.
        assertEquals("", store.runs.single().testResult)
        assertEquals(0, coding.buildCalls)
    }

    @Test
    fun aTestRunThatRanNoTestsBlocksInsteadOfClaimingSuccess() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(
            testOutcome = Result.success(TestResult(true, 0, 0, 0, 0, "no tests found", 50)),
        )

        val outcome = runner(store, coding).run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })

        val blocked = outcome as SelfDevelopmentRunner.Outcome.Blocked
        assertEquals(DevelopmentGapPolicy.SignalKind.NO_TESTS, blocked.gap)
        assertEquals(FailureClass.CONFIGURATION.name, store.runs.single().failureKind)
        assertEquals(0, coding.buildCalls)
    }

    @Test
    fun aFailedBuildIsRecordedAsEvidenceAboutTheCode() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(
            buildOutcome = Result.success(BuildResult(false, "compile error", listOf("Unresolved reference"), emptyList(), 90)),
        )

        val outcome = runner(store, coding).run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })

        val blocked = outcome as SelfDevelopmentRunner.Outcome.Blocked
        assertEquals(DevelopmentGapPolicy.SignalKind.BUILD_FAILED, blocked.gap)
        assertTrue(blocked.reason.contains("Unresolved reference"))
        assertEquals(1, coding.testCalls)
        assertEquals(1, coding.buildCalls)
        // The passing test result survives; the run is still not verified.
        assertTrue(store.runs.single().testResult.isNotBlank())
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, store.runs.single().status)
        assertEquals(FailureClass.CODE.name, store.runs.single().failureKind)
    }

    @Test
    fun aResumeReusesTheRecordedTestResultAndOnlyRunsTheBuild() = runBlocking {
        val store = MemoryRunStore()
        store.seed(
            SelfDevelopmentRunEntity(
                objectiveId = objectiveId,
                branch = plan.branch,
                status = SelfDevelopmentRunStatus.RUNNING.name,
                candidateSha = candidateCommit,
                testResult = "5/5 passed, 0 failed, 0 skipped at abcdef123456",
                starts = 1,
                startedAt = start,
                updatedAt = start,
            ),
        )
        val coding = ScriptedCoding()

        val outcome = runner(store, coding).run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })

        val verified = outcome as SelfDevelopmentRunner.Outcome.Verified
        assertEquals(0, coding.testCalls)
        assertEquals(1, coding.buildCalls)
        // A normal run keeps reuse as the default for the build too.
        assertEquals(false, coding.lastBuildFreshRun)
        assertEquals(0, coding.resolveCommitCalls)
        assertTrue(verified.evidence.contains("5/5 passed, 0 failed, 0 skipped"))
        assertTrue(verified.evidence.contains("build passed in 100 ms"))
    }

    @Test
    fun aFreshRunRequestedByTheOwnerVerifiesTheBlockedCommitAgain() = runBlocking {
        val store = MemoryRunStore()
        store.seed(
            SelfDevelopmentRunPolicy.blocked(
                SelfDevelopmentRunPolicy.withCandidate(
                    SelfDevelopmentRunPolicy.begin(objectiveId, plan.branch, plan.capability, start),
                    candidateCommit,
                ),
                "GitHub Actions 'Android build' concluded 'failure' for abcdef123456 on '${plan.branch}'.",
                DevelopmentGapPolicy.SignalKind.BUILD_FAILED,
                start,
            ),
        )
        val coding = ScriptedCoding()
        val runner = runner(store, coding)

        // Reuse stays the default: until the owner asks again, the blocked run is replayed.
        val replay = runner.run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start + 10 })
        assertTrue(replay is SelfDevelopmentRunner.Outcome.Blocked)
        assertEquals(0, coding.buildCalls)
        assertEquals(0, coding.testCalls)

        SelfDevelopmentLedger(store).reopenForFreshVerification(store.runs.single(), start + 20)
        val verified = runner.run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start + 30 })

        assertTrue(verified is SelfDevelopmentRunner.Outcome.Verified)
        // Both workflows for this commit are dispatched again instead of reusing its failed run.
        assertEquals(true, coding.lastTestFreshRun)
        assertEquals(true, coding.lastBuildFreshRun)
        assertEquals(candidateCommit, coding.lastTestSha)
        assertEquals(SelfDevelopmentRunStatus.VERIFIED.name, store.runs.single().status)
        assertTrue(store.log.any { it.kind == ActivityKind.DECISION.name && it.message.contains("fresh CI run") })
    }

    @Test
    fun anUnapprovedRunBlocksWithoutTouchingGitHub() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding()

        val outcome = runner(store, coding).run(
            objectiveId,
            plan,
            "aura/aura",
            ownerApproved = false,
            now = { start },
        )

        val blocked = outcome as SelfDevelopmentRunner.Outcome.Blocked
        assertNull(blocked.gap)
        assertTrue(blocked.reason.contains("approval", ignoreCase = true))
        assertEquals(0, coding.inspectCalls)
        assertEquals(0, coding.testCalls)
        assertEquals(0, coding.buildCalls)
        // Nothing ran, so no run record claims otherwise.
        assertTrue(store.runs.isEmpty())
    }

    @Test
    fun aMissingCandidateBranchBlocksOnTheObservationWithoutBuilding() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(missingBranch = true)

        val outcome = runner(store, coding).run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })

        val blocked = outcome as SelfDevelopmentRunner.Outcome.Blocked
        assertEquals(DevelopmentGapPolicy.SignalKind.UNVERIFIED_CANDIDATE, blocked.gap)
        assertTrue(blocked.reason.contains("No branch named"))
        assertEquals(0, coding.testCalls)
        assertEquals(0, coding.buildCalls)
        assertNull(store.runs.single().candidateSha)
    }

    @Test
    fun theRecordedEvidenceNamesTheWorkflowRunItCameFrom() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(
            testOutcome = Result.success(
                TestResult(
                    true, 5, 5, 0, 0, "ok", 100,
                    runId = 42,
                    runUrl = "https://github.com/aura/aura/actions/runs/42",
                ),
            ),
            buildOutcome = Result.success(
                BuildResult(
                    true, "ok", emptyList(), emptyList(), 100,
                    runId = 43,
                    runUrl = "https://github.com/aura/aura/actions/runs/43",
                ),
            ),
        )

        runner(store, coding).run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })

        val stored = store.runs.single()
        // A later reader can open the exact run each result came from instead of re-running it.
        assertTrue(stored.testResult.contains("run 42"))
        assertTrue(stored.testResult.contains("runs/42"))
        assertTrue(stored.buildResult.contains("run 43"))
        assertTrue(stored.buildResult.contains("runs/43"))
    }

    @Test
    fun aFailedPreflightBlocksBeforeAnyDispatchAndSpendsNoStart() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(
            preflightFailure = "This run did not start: no active workflow whose name or path mentions 'test'. " +
                "Add an active test workflow with 'on: workflow_dispatch' to 'aura/aura'.",
        )

        val outcome = runner(store, coding).run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })

        val blocked = outcome as SelfDevelopmentRunner.Outcome.Blocked
        assertTrue(blocked.retryable)
        assertNull(blocked.gap)
        assertTrue(blocked.reason.contains("no active workflow"))
        assertEquals(0, coding.testCalls)
        assertEquals(0, coding.buildCalls)
        // Nothing was attempted, so no start was spent and no run record claims otherwise.
        assertTrue(store.runs.isEmpty())
    }

    @Test
    fun thePreflightIsCheckedForTheCandidateBranchBeforeTheFirstDispatch() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding()

        runner(store, coding).run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })

        assertEquals(1, coding.preflightCalls)
        assertEquals(listOf("preflight", "pin", "test", "build"), coding.calls)
    }

    @Test
    fun twoOverlappingCyclesForOneObjectiveNeverDispatchTheVerificationTwice() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(testDelayMs = 120)
        val runner = runner(store, coding)

        // A WorkManager cycle and the owner's own action reaching the same objective at once.
        val outcomes = listOf(
            async(Dispatchers.Default) { runner.run(objectiveId, plan, "aura/aura", true, { start }) },
            async(Dispatchers.Default) { runner.run(objectiveId, plan, "aura/aura", true, { start }) },
        ).awaitAll()

        // The lease is what stops the duplicate dispatch: one run per step, not two.
        assertEquals(1, coding.testCalls)
        assertEquals(1, coding.buildCalls)
        assertEquals(1, store.runs.size)
        // The second call either reports that the run is owned elsewhere, or replays the record the
        // first wrote. Neither path spends a second CI run or invents a block.
        assertTrue(
            outcomes.all {
                it is SelfDevelopmentRunner.Outcome.Verified || it is SelfDevelopmentRunner.Outcome.InProgress
            },
        )
        assertTrue(outcomes.any { it is SelfDevelopmentRunner.Outcome.Verified })
        assertEquals(SelfDevelopmentRunStatus.VERIFIED.name, store.runs.single().status)
    }

    @Test
    fun aRunThatFinishedDuringThePreflightIsReplayedInsteadOfRestarted() = runBlocking {
        val store = MemoryRunStore()
        store.seed(SelfDevelopmentRunPolicy.begin(objectiveId, plan.branch, plan.capability, start))
        val other = SelfDevelopmentLedger(store)
        val coding = ScriptedCoding(
            onPreflight = {
                // A second attempt finishes the whole run while this one is still preflighting,
                // which is the window between the status read and the claim.
                var finished = (
                    other.claim(objectiveId, plan.branch, plan.capability, "attempt-other", start + 1)
                        as SelfDevelopmentLedger.Claim.Acquired
                    ).run
                finished = requireNotNull(other.pin(finished, candidateCommit, start + 1))
                finished = requireNotNull(
                    other.recordTests(
                        finished,
                        "5/5 passed, 0 failed, 0 skipped at abcdef123456",
                        start + 1,
                    ),
                )
                finished = requireNotNull(
                    other.recordBuild(finished, "build passed in 100 ms on abcdef123456", start + 1),
                )
                other.finish(SelfDevelopmentRunPolicy.verified(finished, start + 1))
            },
        )

        val outcome = runner(store, coding)
            .run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start + 2 })

        // The claim lands on a finished record: replay it. Restarting would throw (a finished run
        // is never restarted) and overwrite real evidence; dispatching would spend a second run.
        val verified = outcome as SelfDevelopmentRunner.Outcome.Verified
        assertTrue(verified.evidence.contains(candidateCommit.take(12)))
        assertEquals(0, coding.testCalls)
        assertEquals(0, coding.buildCalls)
        assertEquals(SelfDevelopmentRunStatus.VERIFIED.name, store.runs.single().status)
    }

    @Test
    fun aLostLeaseStopsTheAttemptWithoutWritingOrDispatching() = runBlocking {
        val store = MemoryRunStore().apply { loseLeaseOnRenew = true }
        val coding = ScriptedCoding()

        val outcome = runner(store, coding).run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })

        assertTrue(outcome is SelfDevelopmentRunner.Outcome.InProgress)
        assertEquals(0, coding.testCalls)
        // The new owner's record is authoritative: this attempt wrote nothing.
        assertEquals(SelfDevelopmentRunStatus.RUNNING.name, store.runs.single().status)
        assertEquals("", store.runs.single().lastError)
    }

    @Test
    fun anInfrastructureFailureIsRetriedOnceAndNeverRecordedAsACodeDefect() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(
            testOutcome = Result.failure(GitHubApiException(503, message = "GitHub returned HTTP 503.")),
        )

        val outcome = runner(store, coding).run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })

        val blocked = outcome as SelfDevelopmentRunner.Outcome.Blocked
        assertNull(blocked.gap)
        // Exactly one automatic retry, because a 5xx can pass on a second attempt.
        assertEquals(2, coding.testCalls)
        val stored = store.runs.single()
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, stored.status)
        assertEquals(FailureClass.UNAVAILABLE.name, stored.failureKind)
        assertTrue(stored.lastError.contains("temporarily unavailable"))
        assertTrue(stored.lastError.contains("not a verdict on the change"))
        assertEquals(0, coding.buildCalls)
    }

    @Test
    fun aRateLimitedRunIsNotRetriedAndDoesNotBlameTheCode() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(
            testOutcome = Result.failure(
                GitHubApiException(403, rateLimited = true, message = "GitHub's rate limit is exhausted."),
            ),
        )

        val outcome = runner(store, coding).run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })

        assertNull((outcome as SelfDevelopmentRunner.Outcome.Blocked).gap)
        // A rate limit needs time, not another immediate request.
        assertEquals(1, coding.testCalls)
        assertEquals(FailureClass.RATE_LIMITED.name, store.runs.single().failureKind)
    }

    @Test
    fun aCodeFailureIsRecordedAndNeverRetried() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(
            testOutcome = Result.success(
                TestResult(false, 5, 3, 2, 0, "2 failures", 100, failureClass = FailureClass.CODE),
            ),
        )

        val outcome = runner(store, coding).run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })

        val blocked = outcome as SelfDevelopmentRunner.Outcome.Blocked
        assertEquals(DevelopmentGapPolicy.SignalKind.TESTS_FAILED, blocked.gap)
        assertEquals(1, coding.testCalls)
        assertEquals(FailureClass.CODE.name, store.runs.single().failureKind)
    }

    @Test
    fun anUnverifiedRunIsNotRecordedAsACodeGap() = runBlocking {
        val store = MemoryRunStore()
        val coding = ScriptedCoding(
            testOutcome = Result.success(
                TestResult(false, 0, 0, 0, 0, "cancelled", 100, failureClass = FailureClass.CANCELLED),
            ),
        )

        val outcome = runner(store, coding).run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })

        val blocked = outcome as SelfDevelopmentRunner.Outcome.Blocked
        assertNull(blocked.gap)
        assertEquals(FailureClass.CANCELLED.name, store.runs.single().failureKind)
        assertTrue(blocked.reason.contains("not a verdict on the change"))
    }

    private class ScriptedCoding(
        private var killsDuringTests: Int = 0,
        private val defaultBranch: String = "main",
        private val testOutcome: Result<TestResult> = Result.success(TestResult(true, 5, 5, 0, 0, "ok", 100)),
        private val buildOutcome: Result<BuildResult> = Result.success(BuildResult(true, "ok", emptyList(), emptyList(), 100)),
        private val missingBranch: Boolean = false,
        private val preflightFailure: String? = null,
        private val testDelayMs: Int = 0,
        /** Runs inside the preflight, which is the window before the run is claimed. */
        private val onPreflight: suspend () -> Unit = {},
    ) : ICodingRepository {
        var inspectCalls = 0
        var resolveCommitCalls = 0
        var testCalls = 0
        var buildCalls = 0
        var preflightCalls = 0
        var lastTestSha: String? = null
        var lastTestFreshRun: Boolean? = null
        var lastBuildFreshRun: Boolean? = null
        val calls = mutableListOf<String>()

        override suspend fun inspectRepository(owner: String, repo: String): Result<RepositoryInfo> {
            inspectCalls++
            return Result.success(RepositoryInfo(owner, repo, "https://github.com/$owner/$repo", defaultBranch))
        }

        override suspend fun preflightVerification(
            owner: String,
            repo: String,
            ref: String,
        ): Result<DispatchReadiness> {
            preflightCalls++
            calls += "preflight"
            onPreflight()
            return preflightFailure?.let { Result.failure(IllegalStateException(it)) }
                ?: Result.success(
                    DispatchReadiness(ref, "abcdef1234567890abcdef1234567890abcdef12", "Unit tests", "Android build"),
                )
        }

        override suspend fun resolveCommit(owner: String, repo: String, ref: String): Result<String> {
            resolveCommitCalls++
            calls += "pin"
            return if (missingBranch) {
                // What the real repository throws for a branch GitHub cannot resolve.
                Result.failure(GitHubApiException(404, message = "No branch named '$ref'"))
            } else {
                Result.success("abcdef1234567890abcdef1234567890abcdef12")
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
            calls += "build"
            lastBuildFreshRun = freshRun
            return buildOutcome
        }

        override suspend fun runTests(
            owner: String,
            repo: String,
            ref: String?,
            expectedCommitSha: String?,
            freshRun: Boolean,
        ): Result<TestResult> {
            testCalls++
            calls += "test"
            lastTestSha = expectedCommitSha
            lastTestFreshRun = freshRun
            if (testDelayMs > 0) delay(testDelayMs.toLong())
            if (killsDuringTests > 0) {
                killsDuringTests--
                // Simulates process death: the checkpointed run survives, no result is written.
                throw CancellationException("simulated process death during the test run")
            }
            return testOutcome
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

    @Test
    fun aSupersededAttemptCannotRecordItsResultOverTheNewOwner() = runBlocking {
        // The lease is taken over between the test dispatch and the write that records it.
        val store = MemoryRunStore().apply { loseLeaseOnWrite = true }
        val coding = ScriptedCoding()

        val outcome = runner(store, coding).run(objectiveId, plan, "aura/aura", ownerApproved = true, now = { start })

        // The write is refused by the store, so this attempt reports that another one owns the run
        // instead of recording its result or marking the run blocked.
        assertTrue(outcome is SelfDevelopmentRunner.Outcome.InProgress)
        assertEquals(SelfDevelopmentRunStatus.RUNNING.name, store.runs.single().status)
        assertEquals("", store.runs.single().testResult)
        assertEquals("", store.runs.single().lastError)
        // The dispatch still happened: the lease was valid when it was checked, and losing it
        // afterwards must not be mistaken for a code verdict.
        assertEquals(1, coding.testCalls)
    }

    /**
     * In-memory stand-in for Room. The lease operations are guarded by one mutex so each call is
     * atomic, which is the property the real implementation gets from a single SQL UPDATE; the
     * SQL itself is exercised by `SelfDevelopmentLeaseTest` against a real database.
     */
    private class MemoryRunStore : SelfDevelopmentRunStore {
        private val lock = Mutex()
        val runs = mutableListOf<SelfDevelopmentRunEntity>()
        val log = mutableListOf<AutonomousActivityEntity>()
        private val logFlow = MutableStateFlow<List<AutonomousActivityEntity>>(emptyList())
        private var nextId = 1L

        /** Simulates the lease being taken over by another attempt mid-run. */
        var loseLeaseOnRenew = false

        /** Simulates the lease being taken over between a renew and the write that follows it. */
        var loseLeaseOnWrite = false

        fun seed(run: SelfDevelopmentRunEntity) {
            runs += run.copy(id = nextId++)
        }

        override suspend fun runFor(objectiveId: Long): SelfDevelopmentRunEntity? = lock.withLock {
            runs.firstOrNull { it.objectiveId == objectiveId }
        }

        override suspend fun previousVerifiedRun(
            capability: String,
            excludingObjectiveId: Long,
        ): SelfDevelopmentRunEntity? = lock.withLock {
            runs.filter {
                it.capability == capability &&
                    it.objectiveId != excludingObjectiveId &&
                    it.status == SelfDevelopmentRunStatus.VERIFIED.name &&
                    it.testResult.isNotBlank() &&
                    it.buildResult.isNotBlank()
            }.maxByOrNull { it.finishedAt ?: 0L }
        }

        override suspend fun insertRun(run: SelfDevelopmentRunEntity): Long = lock.withLock {
            if (runs.any { it.objectiveId == run.objectiveId }) {
                -1L
            } else {
                val saved = run.copy(id = nextId++)
                runs += saved
                saved.id
            }
        }

        override suspend fun updateRun(run: SelfDevelopmentRunEntity) = lock.withLock {
            val index = runs.indexOfFirst { it.id == run.id }
            if (index >= 0) runs[index] = run
        }

        override suspend fun claimRun(id: Long, owner: String, until: Long, now: Long): Int = lock.withLock {
            val index = runs.indexOfFirst { it.id == id }
            if (index < 0) return@withLock 0
            val row = runs[index]
            val free = row.leaseOwner == null || row.leaseOwner == owner || (row.leaseUntil ?: 0L) <= now
            if (!free) return@withLock 0
            runs[index] = row.copy(leaseOwner = owner, leaseUntil = until, updatedAt = now)
            1
        }

        override suspend fun renewRunLease(id: Long, owner: String, until: Long, now: Long): Int = lock.withLock {
            if (loseLeaseOnRenew) return@withLock 0
            val index = runs.indexOfFirst { it.id == id }
            if (index < 0 || runs[index].leaseOwner != owner) return@withLock 0
            runs[index] = runs[index].copy(leaseUntil = until, updatedAt = now)
            1
        }

        override suspend fun releaseRunLease(id: Long, owner: String, now: Long): Int = lock.withLock {
            val index = runs.indexOfFirst { it.id == id }
            if (index < 0 || runs[index].leaseOwner != owner) return@withLock 0
            runs[index] = runs[index].copy(leaseOwner = null, leaseUntil = null, updatedAt = now)
            1
        }

        private fun ownedIndex(id: Long, owner: String): Int? {
            val index = runs.indexOfFirst { it.id == id }
            if (index < 0 || runs[index].leaseOwner != owner) return null
            return index
        }

        override suspend fun resumeRunIfOwned(id: Long, owner: String, starts: Int, now: Long): Int =
            lock.withLock {
                val index = ownedIndex(id, owner) ?: return@withLock 0
                runs[index] = runs[index].copy(starts = starts, updatedAt = now)
                1
            }

        override suspend fun pinRunIfOwned(id: Long, owner: String, sha: String, now: Long): Int =
            lock.withLock {
                val index = ownedIndex(id, owner) ?: return@withLock 0
                runs[index] = runs[index].copy(candidateSha = sha, updatedAt = now)
                1
            }

        override suspend fun recordTestsIfOwned(id: Long, owner: String, detail: String, now: Long): Int =
            lock.withLock {
                if (loseLeaseOnWrite) return@withLock 0
                val index = ownedIndex(id, owner) ?: return@withLock 0
                runs[index] = runs[index].copy(testResult = detail, updatedAt = now)
                1
            }

        override suspend fun recordBuildIfOwned(id: Long, owner: String, detail: String, now: Long): Int =
            lock.withLock {
                if (loseLeaseOnWrite) return@withLock 0
                val index = ownedIndex(id, owner) ?: return@withLock 0
                runs[index] = runs[index].copy(buildResult = detail, updatedAt = now)
                1
            }

        override suspend fun finishRunIfOwned(
            id: Long,
            owner: String,
            status: String,
            reason: String,
            gapKind: String?,
            failureKind: String?,
            now: Long,
        ): Int = lock.withLock {
            if (loseLeaseOnWrite) return@withLock 0
            val index = ownedIndex(id, owner) ?: return@withLock 0
            runs[index] = runs[index].copy(
                status = status,
                lastError = reason,
                gapKind = gapKind,
                failureKind = failureKind,
                finishedAt = now,
                updatedAt = now,
                leaseOwner = null,
                leaseUntil = null,
            )
            1
        }

        override suspend fun recordInspection(
            objectiveId: Long,
            baseCommit: String,
            candidateCommit: String?,
            now: Long,
        ): Int = lock.withLock {
            val index = runs.indexOfFirst { it.objectiveId == objectiveId }
            if (index < 0) return@withLock 0
            runs[index] = runs[index].copy(
                inspectionBaseCommit = baseCommit,
                inspectionCommit = candidateCommit,
                inspectionRecordedAt = now,
            )
            1
        }

        override suspend fun appendActivity(activity: AutonomousActivityEntity): Long = lock.withLock {
            val saved = activity.copy(id = nextId++)
            log += saved
            logFlow.value = log.toList()
            saved.id
        }

        // Mirrors the Room query, which returns the newest entries first.
        override fun observeRecentActivity(limit: Int): Flow<List<AutonomousActivityEntity>> =
            logFlow.map { entries -> entries.sortedByDescending { it.id }.take(limit) }

        override fun observeRecentActivityForStage(
            stage: String,
            limit: Int,
        ): Flow<List<AutonomousActivityEntity>> = logFlow.map { entries ->
            entries.filter { it.stage == stage }.sortedByDescending { it.id }.take(limit)
        }

        // Mirrors the Room query: one exact detail for one objective and stage.
        override suspend fun recordedStageEntry(
            objectiveId: Long,
            stage: String,
            detail: String,
        ): AutonomousActivityEntity? = lock.withLock {
            log.filter {
                it.objectiveId == objectiveId && it.stage == stage && it.detail == detail
            }.maxByOrNull { it.id }
        }
    }
}

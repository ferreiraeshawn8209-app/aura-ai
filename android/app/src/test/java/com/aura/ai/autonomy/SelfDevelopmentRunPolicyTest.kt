package com.aura.ai.autonomy

import com.aura.ai.coding.domain.FailureClass
import com.aura.ai.data.local.entity.SelfDevelopmentRunStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfDevelopmentRunPolicyTest {
    private val now = 5_000_000L
    private val sha = "abcdef1234567890abcdef1234567890abcdef12"
    private val plan = SelfDevelopmentPolicy.plan(objectiveId = 1, title = "Harden memory search")

    private fun fresh() = SelfDevelopmentRunPolicy.begin(
        objectiveId = 1,
        branch = plan.branch,
        capability = plan.capability,
        now = 0,
    )

    @Test
    fun aRunStartsWithNoRecordedEvidenceAndOneStart() {
        val run = fresh()

        assertEquals(SelfDevelopmentRunStatus.RUNNING.name, run.status)
        assertEquals(plan.capability, run.capability)
        assertEquals(1, run.starts)
        assertNull(run.candidateSha)
        assertEquals("", run.testResult)
        assertEquals("", run.buildResult)
        assertNull(run.finishedAt)
    }

    @Test
    fun aRunIsBlockedAfterTheStartBudgetIsSpent() {
        var run = fresh()
        assertTrue(SelfDevelopmentRunPolicy.canStart(run))
        run = SelfDevelopmentRunPolicy.restart(run, now)
        assertTrue(SelfDevelopmentRunPolicy.canStart(run))
        run = SelfDevelopmentRunPolicy.restart(run, now)
        assertFalse(SelfDevelopmentRunPolicy.canStart(run))
        assertEquals(SelfDevelopmentRunPolicy.MAX_STARTS, run.starts)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aFinishedRunIsNeverRestarted() {
        val verified = SelfDevelopmentRunPolicy.verified(
            SelfDevelopmentRunPolicy.withBuild(
                SelfDevelopmentRunPolicy.withTests(
                    SelfDevelopmentRunPolicy.withCandidate(fresh(), sha),
                    "5/5 passed",
                ),
                "build passed",
            ),
            now,
        )

        SelfDevelopmentRunPolicy.restart(verified, now)
    }

    @Test
    fun aRunCannotBeVerifiedWithoutTheCommitAndBothResults() {
        val pinned = SelfDevelopmentRunPolicy.withCandidate(fresh(), sha)
        val tested = SelfDevelopmentRunPolicy.withTests(pinned, "5/5 passed, 0 failed, 0 skipped")

        val missingBuild = runCatching { SelfDevelopmentRunPolicy.verified(tested, now) }
        val missingTests = runCatching {
            SelfDevelopmentRunPolicy.verified(SelfDevelopmentRunPolicy.withBuild(pinned, "build passed"), now)
        }
        val missingCommit = runCatching {
            SelfDevelopmentRunPolicy.verified(
                SelfDevelopmentRunPolicy.withBuild(
                    SelfDevelopmentRunPolicy.withTests(fresh(), "5/5 passed"),
                    "build passed",
                ),
                now,
            )
        }

        assertTrue(missingBuild.exceptionOrNull() is IllegalArgumentException)
        assertTrue(missingTests.exceptionOrNull() is IllegalArgumentException)
        assertTrue(missingCommit.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun aVerifiedRunKeepsTheEvidenceAndClearsTheError() {
        val run = SelfDevelopmentRunPolicy.verified(
            SelfDevelopmentRunPolicy.withBuild(
                SelfDevelopmentRunPolicy.withTests(
                    SelfDevelopmentRunPolicy.withCandidate(fresh().copy(lastError = "old"), sha),
                    "5/5 passed, 0 failed, 0 skipped",
                ),
                "build passed in 900 ms on abcdef123456",
            ),
            now,
        )

        assertEquals(SelfDevelopmentRunStatus.VERIFIED.name, run.status)
        assertEquals(sha, run.candidateSha)
        assertEquals("5/5 passed, 0 failed, 0 skipped", run.testResult)
        assertEquals("build passed in 900 ms on abcdef123456", run.buildResult)
        assertEquals("", run.lastError)
        assertNull(run.gapKind)
        assertEquals(now, run.finishedAt)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aStoppedRunMustRecordWhyItStopped() {
        SelfDevelopmentRunPolicy.blocked(fresh(), "   ", now = now)
    }

    @Test
    fun aStopKeepsItsGapOnlyWhenItIsAnObservationAboutTheCode() {
        val gap = SelfDevelopmentRunPolicy.blocked(
            fresh(),
            "2 test(s) failed",
            DevelopmentGapPolicy.SignalKind.TESTS_FAILED,
            now,
        )
        val infra = SelfDevelopmentRunPolicy.blocked(fresh(), "Tests could not run: 503", null, now)

        assertEquals(DevelopmentGapPolicy.SignalKind.TESTS_FAILED, SelfDevelopmentRunPolicy.gap(gap))
        assertNull(SelfDevelopmentRunPolicy.gap(infra))
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, gap.status)
        assertEquals(now, gap.finishedAt)
    }

    @Test
    fun theOwnerCanReopenABlockedRunSoTheSameCommitIsVerifiedByANewCiRun() {
        val blocked = SelfDevelopmentRunPolicy.blocked(
            SelfDevelopmentRunPolicy.withTests(
                SelfDevelopmentRunPolicy.withCandidate(fresh().copy(starts = SelfDevelopmentRunPolicy.MAX_STARTS), sha),
                "5/5 passed, 0 failed, 0 skipped",
            ),
            "The build failed: compile error",
            DevelopmentGapPolicy.SignalKind.BUILD_FAILED,
            now,
        )

        val reopened = SelfDevelopmentRunPolicy.reopenForFreshVerification(blocked, now + 5)

        assertEquals(SelfDevelopmentRunStatus.RUNNING.name, reopened.status)
        assertTrue(reopened.freshVerification)
        assertEquals("", reopened.lastError)
        assertNull(reopened.gapKind)
        assertNull(reopened.finishedAt)
        // The owner's request starts a new attempt budget, or it could never be carried out.
        assertEquals(0, reopened.starts)
        assertTrue(SelfDevelopmentRunPolicy.canStart(reopened))
        // The commit and the evidence already proven for it survive; only the stop is cleared.
        assertEquals(sha, reopened.candidateSha)
        assertEquals("5/5 passed, 0 failed, 0 skipped", reopened.testResult)
    }

    @Test(expected = IllegalArgumentException::class)
    fun onlyABlockedRunCanBeReopenedForAFreshRun() {
        SelfDevelopmentRunPolicy.reopenForFreshVerification(fresh(), now)
    }

    @Test
    fun progressReportsWhatIsActuallyRecorded() {
        assertEquals("No durable verification run yet.", SelfDevelopmentRunPolicy.progress(null))

        val pinned = SelfDevelopmentRunPolicy.withCandidate(fresh(), sha)
        val running = SelfDevelopmentRunPolicy.progress(pinned)
        assertTrue(running.contains("candidate abcdef123456"))
        assertTrue(running.contains("tests not run"))
        assertTrue(running.contains("build not run"))

        val blocked = SelfDevelopmentRunPolicy.progress(
            SelfDevelopmentRunPolicy.blocked(pinned, "The build failed: compile error", now = now),
        )
        assertTrue(blocked.contains("Blocked: The build failed: compile error"))
    }

    @Test
    fun evidenceNamesThePinnedCommitAndBothRecordedResults() {
        val verified = SelfDevelopmentRunPolicy.verified(
            SelfDevelopmentRunPolicy.withBuild(
                SelfDevelopmentRunPolicy.withTests(
                    SelfDevelopmentRunPolicy.withCandidate(fresh(), sha),
                    "9/10 passed, 0 failed, 1 skipped",
                ),
                "build passed in 1200 ms on abcdef123456",
            ),
            now,
        )

        val evidence = SelfDevelopmentRunPolicy.evidence(verified, plan)

        assertTrue(evidence.contains("Verified candidate branch '${plan.branch}'"))
        assertTrue(evidence.contains("abcdef123456"))
        assertTrue(evidence.contains("build passed in 1200 ms"))
        assertTrue(evidence.contains("9/10 passed, 0 failed, 1 skipped"))
        assertTrue(evidence.contains("Nothing was merged or deployed"))
    }

    @Test
    fun aLeaseOutlivesTheLongestStepItCovers() {
        // The lease is renewed between steps, so it must outlast one workflow wait (15 minutes).
        assertTrue(SelfDevelopmentRunPolicy.LEASE_MS > 15 * 60 * 1000L)
    }

    @Test
    fun anOwnedRunCarriesATimedLeaseAndFinishingReleasesIt() {
        val claimed = SelfDevelopmentRunPolicy.begin(
            objectiveId = 1,
            branch = plan.branch,
            capability = plan.capability,
            now = now,
            leaseOwner = "attempt-a",
        )

        assertEquals("attempt-a", claimed.leaseOwner)
        assertEquals(now + SelfDevelopmentRunPolicy.LEASE_MS, claimed.leaseUntil)

        val renewed = SelfDevelopmentRunPolicy.renewed(claimed, now + 1_000, now)
        assertEquals(now + 1_000, renewed.leaseUntil)

        val released = SelfDevelopmentRunPolicy.released(renewed, now)
        assertNull(released.leaseOwner)
        assertNull(released.leaseUntil)
    }

    @Test
    fun aStopRecordsItsFailureClassAndOnlyACodeFailureKeepsAGap() {
        val code = SelfDevelopmentRunPolicy.blocked(
            fresh(),
            "The build failed: compile error",
            DevelopmentGapPolicy.SignalKind.BUILD_FAILED,
            now,
            FailureClass.CODE,
        )
        val infra = SelfDevelopmentRunPolicy.blocked(
            fresh(),
            "Tests could not run (GitHub temporarily unavailable).",
            null,
            now,
            FailureClass.UNAVAILABLE,
        )

        assertEquals(FailureClass.CODE.name, code.failureKind)
        assertEquals(FailureClass.UNAVAILABLE.name, infra.failureKind)
        assertNull(infra.gapKind)
    }

    @Test
    fun reopeningForAFreshRunAlsoClearsALeaseLeftByAKilledAttempt() {
        val blocked = SelfDevelopmentRunPolicy.blocked(
            SelfDevelopmentRunPolicy.begin(1, plan.branch, plan.capability, now, leaseOwner = "attempt-a"),
            "Tests could not run (GitHub temporarily unavailable).",
            null,
            now,
            FailureClass.UNAVAILABLE,
        )

        val reopened = SelfDevelopmentRunPolicy.reopenForFreshVerification(blocked, now + 1)

        // The owner is taking the run over, so a dead attempt's lease must not delay it.
        assertNull(reopened.leaseOwner)
        assertNull(reopened.leaseUntil)
        assertNull(reopened.failureKind)
    }
}

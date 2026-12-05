package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InspectionEvidencePolicyTest {
    private val pinned = "abcdef1234567890abcdef1234567890abcdef12"
    private val base = "1111111111111111111111111111111111111111"
    private val otherBase = "3333333333333333333333333333333333333333"
    private val recordedAt = 10_000L

    @Test
    fun anUnchangedPinnedCommitWithFreshCompletedEvidenceIsReused() {
        val run = run(pinned = pinned, base = base, candidate = pinned, recorded = recordedAt)

        val decision = InspectionEvidencePolicy.decide(run, now = recordedAt + 60_000)

        val check = decision as InspectionEvidencePolicy.Decision.CheckBase
        assertEquals(pinned, check.evidence.candidateCommit)
        assertEquals(base, check.evidence.baseCommit)
        // The recorded base head must still be the live one; the same commit is not enough.
        assertTrue(InspectionEvidencePolicy.matchesBase(check.evidence, base))
    }

    @Test
    fun aRunThatStoppedBeforePinningReusesOnlyItsFourFileReads() {
        // The candidate branch did not exist, so the pass recorded the four reads without a
        // candidate commit.
        val run = run(pinned = null, base = base, candidate = null, recorded = recordedAt)

        val decision = InspectionEvidencePolicy.decide(run, now = recordedAt + 60_000)

        val check = decision as InspectionEvidencePolicy.Decision.CheckBaseReadsOnly
        assertEquals(base, check.evidence.baseCommit)
        assertNull(check.evidence.candidateCommit)
        assertTrue(check.reason.contains("stopped before pinning"))
        // The four reads are reusable only while the base head they read is still the live one.
        assertTrue(InspectionEvidencePolicy.matchesBase(check.evidence, base))
        assertFalse(InspectionEvidencePolicy.matchesBase(check.evidence, otherBase))
    }

    @Test
    fun aRunThatStoppedBeforePinningWithoutUsableEvidenceStillInspects() {
        // The branch may exist now, but no completed read was recorded, so nothing may be reused.
        val noEvidence = run(pinned = null, base = base, candidate = null, recorded = null)
        assertTrue(
            (
                InspectionEvidencePolicy.decide(noEvidence, now = recordedAt)
                    as InspectionEvidencePolicy.Decision.Inspect
                ).reason.contains("no completed inspection"),
        )

        // A recorded read is still bounded by age: the files may have moved since.
        val stale = run(pinned = null, base = base, candidate = null, recorded = recordedAt)
        assertTrue(
            (
                InspectionEvidencePolicy.decide(
                    stale,
                    now = recordedAt + InspectionEvidencePolicy.MAX_AGE_MS + 1,
                ) as InspectionEvidencePolicy.Decision.Inspect
                ).reason.contains("minute(s) old"),
        )
    }

    @Test
    fun aChangedPinnedCommitRunsTheInspectionAgain() {
        val run = run(pinned = pinned, base = base, candidate = pinned, recorded = recordedAt)

        val decision = InspectionEvidencePolicy.decide(
            run.copy(candidateSha = "2222222222222222222222222222222222222222"),
            now = recordedAt + 60_000,
        )

        val inspect = decision as InspectionEvidencePolicy.Decision.Inspect
        assertTrue(inspect.reason.contains("pinned candidate commit changed"))
    }

    @Test
    fun missingEvidenceAlwaysRunsTheInspection() {
        val recorded = run(pinned = pinned, base = base, candidate = pinned, recorded = recordedAt)

        // No durable run at all.
        val noRun = InspectionEvidencePolicy.decide(null, now = recordedAt)
        assertTrue((noRun as InspectionEvidencePolicy.Decision.Inspect).reason.contains("no durable run"))

        // A pinned run whose inspection recorded nothing.
        val noEvidence = InspectionEvidencePolicy.decide(
            recorded.copy(
                inspectionBaseCommit = null,
                inspectionCommit = null,
                inspectionRecordedAt = null,
            ),
            now = recordedAt,
        )
        assertTrue(
            (noEvidence as InspectionEvidencePolicy.Decision.Inspect).reason.contains("no completed inspection"),
        )
        assertNull(
            InspectionEvidencePolicy.evidenceOf(
                recorded.copy(inspectionCommit = null, inspectionRecordedAt = null),
            ),
        )
    }

    @Test
    fun staleOrImpossibleEvidenceIsNotReused() {
        val recorded = run(pinned = pinned, base = base, candidate = pinned, recorded = recordedAt)

        // Older than the bound: a base branch force-pushed away and back, or a long pause, must
        // not let an old observation stand in for the current refs.
        val stale = InspectionEvidencePolicy.decide(
            recorded,
            now = recordedAt + InspectionEvidencePolicy.MAX_AGE_MS + 1,
        )
        assertTrue((stale as InspectionEvidencePolicy.Decision.Inspect).reason.contains("minute(s) old"))

        // A recorded time in the future cannot be trusted at all.
        val future = InspectionEvidencePolicy.decide(recorded, now = recordedAt - 1)
        assertTrue((future as InspectionEvidencePolicy.Decision.Inspect).reason.contains("future"))
    }

    @Test
    fun aMovedOrUnreadableBaseHeadIsNeverTreatedAsUnchanged() {
        val evidence = requireNotNull(
            InspectionEvidencePolicy.evidenceOf(
                run(pinned = pinned, base = base, candidate = pinned, recorded = recordedAt),
            ),
        )

        assertTrue(InspectionEvidencePolicy.matchesBase(evidence, base))
        assertTrue(InspectionEvidencePolicy.matchesBase(evidence, "  $base  "))
        assertFalse(InspectionEvidencePolicy.matchesBase(evidence, otherBase))
        // A head that could not be read proves nothing, so it cannot be treated as unchanged.
        assertFalse(InspectionEvidencePolicy.matchesBase(evidence, null))
        assertFalse(InspectionEvidencePolicy.matchesBase(evidence, "   "))
    }

    private fun run(
        pinned: String?,
        base: String?,
        candidate: String?,
        recorded: Long?,
    ): SelfDevelopmentRunEntity = SelfDevelopmentRunEntity(
        objectiveId = 7,
        branch = "aura/self-dev-7-harden-memory-search",
        capability = "harden-memory-search",
        status = SelfDevelopmentRunStatus.BLOCKED.name,
        candidateSha = pinned,
        lastError = "The build failed: compile error",
        starts = 1,
        startedAt = 1_000,
        updatedAt = 2_000,
        finishedAt = 2_000,
        inspectionBaseCommit = base,
        inspectionCommit = candidate,
        inspectionRecordedAt = recorded,
    )
}

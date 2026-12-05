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

        // A run that was never pinned to a commit.
        val unpinned = InspectionEvidencePolicy.decide(
            recorded.copy(candidateSha = null),
            now = recordedAt,
        )
        assertTrue((unpinned as InspectionEvidencePolicy.Decision.Inspect).reason.contains("pinned"))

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
        assertFalse(InspectionEvidencePolicy.matchesBase(evidence, "3333333333333333333333333333333333333333"))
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

package com.aura.ai.autonomy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevelopmentProposalPolicyTest {
    private fun gap(
        kind: DevelopmentGapPolicy.SignalKind,
        detail: String = "compileDebugKotlin failed: unresolved reference",
        path: String? = "app/src/main/Foo.kt",
    ) = DevelopmentGapPolicy.identify(
        listOf(DevelopmentGapPolicy.Signal(kind, detail, path)),
    ).single()

    @Test
    fun aFailingBuildBecomesAnOrderedProposalWithACheckForEveryStep() {
        val proposal = requireNotNull(DevelopmentProposalPolicy.propose(gap(DevelopmentGapPolicy.SignalKind.BUILD_FAILED)))

        assertTrue(proposal.steps.isNotEmpty())
        assertTrue(proposal.steps.size <= DevelopmentProposalPolicy.MAX_STEPS)
        proposal.steps.forEach { step ->
            assertTrue(step.instruction.isNotBlank())
            // Every step names something observable, never "it works now".
            assertTrue(step.verification.isNotBlank())
        }
        assertEquals(listOf("app/src/main/Foo.kt"), proposal.files)
        assertEquals("compileDebugKotlin failed: unresolved reference", proposal.evidence)
        // The smallest change comes after the failure was reproduced, not before it.
        assertTrue(proposal.steps.first().instruction.contains("Read app/src/main/Foo.kt"))
    }

    @Test
    fun theProposalUsesTheSameCapabilityKeyAsTheVerificationRunWould() {
        val observed = gap(DevelopmentGapPolicy.SignalKind.TESTS_FAILED)
        val proposal = requireNotNull(DevelopmentProposalPolicy.propose(observed))
        // The objective created from this gap carries the same title, so the two keys must match
        // or a later run is compared with the wrong baseline.
        val verification = SelfDevelopmentPolicy.plan(objectiveId = 412, title = observed.title)

        assertEquals(verification.capability, proposal.capability)
    }

    @Test
    fun noFileIsInventedWhenTheObservationNamedNone() {
        val proposal = requireNotNull(
            DevelopmentProposalPolicy.propose(gap(DevelopmentGapPolicy.SignalKind.NO_TESTS, path = null)),
        )

        assertTrue(proposal.files.isEmpty())
        val rendered = DevelopmentProposalPolicy.render(proposal)
        assertTrue(rendered.contains(DevelopmentProposalPolicy.NO_FILES_NOTE))
    }

    @Test
    fun everyObservedKindProducesAProposalWithACheckableStep() {
        DevelopmentGapPolicy.SignalKind.entries.forEach { kind ->
            val proposal = requireNotNull(DevelopmentProposalPolicy.propose(gap(kind))) { "no proposal for $kind" }
            assertTrue("$kind has no steps", proposal.steps.isNotEmpty())
            assertTrue(
                "$kind has no verification command to check",
                proposal.steps.any { it.verification.isNotBlank() },
            )
        }
    }

    @Test
    fun aGapWithoutAnObservationIsNotTurnedIntoAProposal() {
        // identify() already drops blank details, so nothing can be planned from an empty one.
        val gaps = DevelopmentGapPolicy.identify(
            listOf(DevelopmentGapPolicy.Signal(DevelopmentGapPolicy.SignalKind.BUILD_FAILED, "  ")),
        )

        assertTrue(gaps.isEmpty())
    }

    @Test
    fun theProposalNeverClaimsTheChangeWasMadeOrVerified() {
        val rendered = DevelopmentProposalPolicy.render(
            requireNotNull(DevelopmentProposalPolicy.propose(gap(DevelopmentGapPolicy.SignalKind.BUILD_FAILED))),
        )

        assertTrue(rendered.contains(DevelopmentProposalPolicy.NOTE))
        assertTrue(rendered.contains("has not made this change"))
        assertTrue(rendered.contains("Nothing is merged or deployed"))
        // No output may read as a green result for work that does not exist yet.
        assertFalse(rendered.contains("Verified at"))
        assertFalse(rendered.contains("build passed"))
    }

    @Test
    fun aGapDerivedObjectiveDoesNotQueueItsOwnMissingBranchAgain() {
        // Its branch only exists once the proposed change is implemented, so this stop is the
        // expected state rather than a new observation.
        assertFalse(
            DevelopmentProposalPolicy.queuesFollowUp(
                "gap:unverified_candidate:aura/self-dev-3-candidate",
                DevelopmentGapPolicy.SignalKind.UNVERIFIED_CANDIDATE,
            ),
        )
    }

    @Test
    fun aRealFailureInsideAGapDerivedObjectiveIsStillQueued() {
        assertTrue(
            DevelopmentProposalPolicy.queuesFollowUp(
                "gap:build_failed:repository",
                DevelopmentGapPolicy.SignalKind.BUILD_FAILED,
            ),
        )
        assertTrue(
            DevelopmentProposalPolicy.queuesFollowUp(
                "gap:tests_failed:repository",
                DevelopmentGapPolicy.SignalKind.TESTS_FAILED,
            ),
        )
    }

    @Test
    fun anObjectiveThatDidNotComeFromAGapKeepsTheExistingBehaviour() {
        assertTrue(
            DevelopmentProposalPolicy.queuesFollowUp(
                "self-dev:harden-memory-search",
                DevelopmentGapPolicy.SignalKind.UNVERIFIED_CANDIDATE,
            ),
        )
        assertTrue(DevelopmentProposalPolicy.queuesFollowUp(null, DevelopmentGapPolicy.SignalKind.UNVERIFIED_CANDIDATE))
        assertTrue(DevelopmentProposalPolicy.isGapDerived("  gap:open_marker:README.md  "))
        assertFalse(DevelopmentProposalPolicy.isGapDerived("gapX:not-a-gap"))
    }

    @Test
    fun anUnobservedGapIsNotPlannedAtAll() {
        // A gap whose detail was trimmed away cannot be proposed, so a caller cannot act on
        // nothing: the policy returns null rather than inventing steps.
        val unobserved = DevelopmentGapPolicy.Gap(
            sourceKey = "gap:build_failed:repository",
            title = "Fix the failing build",
            priority = DevelopmentGapPolicy.SignalKind.BUILD_FAILED.priorityForTest(),
            detail = "   ",
            kind = DevelopmentGapPolicy.SignalKind.BUILD_FAILED,
        )

        assertNull(DevelopmentProposalPolicy.propose(unobserved))
    }

    private fun DevelopmentGapPolicy.SignalKind.priorityForTest() =
        DevelopmentGapPolicy.identify(listOf(DevelopmentGapPolicy.Signal(this, "x"))).single().priority
}

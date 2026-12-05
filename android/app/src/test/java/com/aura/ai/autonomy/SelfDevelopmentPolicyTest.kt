package com.aura.ai.autonomy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfDevelopmentPolicyTest {
    private val plan = SelfDevelopmentPolicy.plan(objectiveId = 7, title = "Harden memory search")
    private val candidateCommit = "abcdef1234567890"

    @Test
    fun planNamesAnIsolatedBranchAndKeepsTheBaseAsRestorePoint() {
        assertTrue(plan.branch.startsWith("aura/self-dev-"))
        assertTrue(plan.branch.contains("7"))
        assertEquals("main", plan.baseBranch)
        assertTrue(SelfDevelopmentPolicy.isIsolated(plan, "main"))
        assertTrue(SelfDevelopmentPolicy.isIsolated(plan, "trunk"))
    }

    @Test
    fun theCapabilityKeyIsStableAcrossObjectivesWhileTheBranchIsNot() {
        val first = SelfDevelopmentPolicy.plan(objectiveId = 7, title = "Harden memory search")
        val second = SelfDevelopmentPolicy.plan(objectiveId = 19, title = "Harden memory search")
        val other = SelfDevelopmentPolicy.plan(objectiveId = 20, title = "Improve memory recall")

        assertEquals("harden-memory-search", first.capability)
        assertEquals(first.capability, second.capability)
        // Every objective still gets its own review branch, which can never be a baseline key.
        assertTrue(first.branch != second.branch)
        assertEquals("improve-memory-recall", other.capability)
    }

    @Test
    fun theDefaultBranchIsNeverConsideredIsolated() {
        val onDefault = plan.copy(branch = "main")

        assertTrue(!SelfDevelopmentPolicy.isIsolated(onDefault, "main"))
    }

    @Test
    fun evidenceNamesTheCandidateCommitAndTheRecordedResults() {
        val evidence = SelfDevelopmentPolicy.evidence(
            plan = plan,
            candidateCommit = candidateCommit,
            buildDetail = "build passed in 1200 ms on abcdef123456",
            testDetail = "9/10 passed, 0 failed, 1 skipped",
        )

        assertTrue(evidence.contains(plan.branch))
        assertTrue(evidence.contains("build passed in 1200 ms"))
        assertTrue(evidence.contains("9/10 passed, 0 failed, 1 skipped"))
        // Evidence must name the candidate commit it verified, not the default branch.
        assertTrue(evidence.contains("Verified candidate branch"))
        assertTrue(evidence.contains("successful run for the default branch"))
        assertTrue(evidence.contains("abcdef123456"))
        assertTrue(evidence.contains("restore point"))
        assertTrue(evidence.contains("Nothing was merged or deployed"))
    }

    @Test
    fun missingEvidenceIsLabelledInsteadOfInvented() {
        val evidence = SelfDevelopmentPolicy.evidence(plan, candidateCommit = null, buildDetail = "", testDetail = "")

        assertTrue(evidence.contains("unrecorded commit"))
        assertTrue(evidence.contains("Build: no build evidence"))
        assertTrue(evidence.contains("Tests: no test evidence"))
    }
}

package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubCompareCommandRouterTest {
    @Test
    fun parsesNamedBranchComparison() {
        val step = GitHubCompareCommandRouter.route("Compare branch main to branch feature/voice")

        assertEquals("github_compare_refs", step?.tool)
        assertEquals(mapOf("base" to "main", "head" to "feature/voice"), step?.args)
    }

    @Test
    fun parsesGitHubThreeDotDiffSyntax() {
        val step = GitHubCompareCommandRouter.route("Diff release/1.2...feature/new-screen")

        assertEquals(mapOf("base" to "release/1.2", "head" to "feature/new-screen"), step?.args)
    }

    @Test
    fun leavesNonComparisonRequestsAlone() {
        assertNull(GitHubCompareCommandRouter.route("Explain the difference between these two ideas"))
        assertNull(GitHubCompareCommandRouter.route("Compare branch main to branch "))
    }
}

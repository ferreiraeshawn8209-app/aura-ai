package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubMergeCommandRouterTest {
    @Test
    fun routesExactPullNumberUsingSavedRepository() {
        val step = GitHubMergeCommandRouter.route("Merge PR #27")

        assertEquals("github_merge_pull_request", step?.tool)
        assertEquals(mapOf("pull_number" to "27"), step?.args)
    }

    @Test
    fun routesExactRepositoryAndValidatesPullNumberInGitHubUrl() {
        val step = GitHubMergeCommandRouter.route("Merge pull request 27 in https://github.com/aura/business-app/pull/27")

        assertEquals(mapOf("owner" to "aura", "repo" to "business-app", "pull_number" to "27"), step?.args)
        assertTrue(GitHubMergeCommandRouter.route("Merge PR #27 in https://github.com/aura/business-app/pull/28")?.tool == null)
    }

    @Test
    fun asksForMissingExactNumberAndLeavesAdviceQuestionsAlone() {
        val missing = GitHubMergeCommandRouter.route("Merge PR")

        assertNull(missing?.tool)
        assertTrue(missing?.description.orEmpty().contains("exact pull request number"))
        assertNull(GitHubMergeCommandRouter.route("How do I merge a pull request?"))
    }
}

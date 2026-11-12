package com.aura.ai.agent.tool

import com.aura.ai.coding.data.repository.GitHubCodingRepository
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class MergeGitHubPullRequestToolTest {
    @Test
    fun exactPrNumberUsesTheSavedBusinessRepository() = runTest {
        val github = mock<GitHubCodingRepository>()
        whenever(github.mergePullRequest("aura", "business-app", 27))
            .thenReturn(Result.success("Pull request #27 merged."))
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(flowOf(T1000Settings(githubBusinessRepository = "aura/business-app")))
        val tool = MergeGitHubPullRequestTool(github, settings)

        val result = tool.execute(mapOf("pull_number" to "27"))

        assertTrue(result.success)
        verify(github).mergePullRequest("aura", "business-app", 27)
    }
}

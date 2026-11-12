package com.aura.ai.agent.tool

import com.aura.ai.coding.data.repository.GitHubCodingRepository
import com.aura.ai.coding.domain.GitHubFileChange
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class GitHubCodeChangePullRequestToolTest {
    @Test
    fun usesSavedRepositoryAndParsesTheRequestedFileOperations() = runTest {
        val github = mock<GitHubCodingRepository>()
        whenever(
            github.publishCodeChangesAsPullRequest(
                "acme",
                "business-app",
                "main",
                "Fix settings screen",
                "Keep the updated defaults.",
                listOf(GitHubFileChange("android/app/Settings.kt", "MODIFY", "class Settings")),
            ),
        ).thenReturn(Result.success("Opened pull request #53."))
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(flowOf(T1000Settings(githubBusinessRepository = "acme/business-app")))
        val tool = GitHubCodeChangePullRequestTool(github, settings)

        val result = tool.execute(
            mapOf(
                "base" to "main",
                "title" to "Fix settings screen",
                "body" to "Keep the updated defaults.",
                "changes" to """[{"path":"android/app/Settings.kt","operation":"MODIFY","content":"class Settings"}]""",
            ),
        )

        assertTrue(result.success)
        verify(github).publishCodeChangesAsPullRequest(
            "acme",
            "business-app",
            "main",
            "Fix settings screen",
            "Keep the updated defaults.",
            listOf(GitHubFileChange("android/app/Settings.kt", "MODIFY", "class Settings")),
        )
    }
}

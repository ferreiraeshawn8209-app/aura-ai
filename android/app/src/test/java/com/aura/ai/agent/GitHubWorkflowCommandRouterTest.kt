package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubWorkflowCommandRouterTest {
    @Test
    fun routesSingleBuildCommandForSavedGitHubProject() {
        val step = GitHubWorkflowCommandRouter.route("Build my GitHub project")

        assertEquals("github_run_project_workflow", step?.tool)
        assertEquals(mapOf("intent" to "build"), step?.args)
    }

    @Test
    fun routesCombinedBuildAndDeployOnRequestedBranch() {
        val step = GitHubWorkflowCommandRouter.route("Build and deploy my repo on branch release/1.2")

        assertEquals(mapOf("intent" to "build,deploy", "branch" to "release/1.2"), step?.args)
    }

    @Test
    fun doesNotCaptureAppCreationAsAWorkflowDispatch() {
        assertNull(GitHubWorkflowCommandRouter.route("Create a web app and publish it to my GitHub repository"))
        assertNull(GitHubWorkflowCommandRouter.route("Build a tracker app and publish it to GitHub"))
        assertNull(GitHubWorkflowCommandRouter.route("What should I build for my business?"))
    }
}

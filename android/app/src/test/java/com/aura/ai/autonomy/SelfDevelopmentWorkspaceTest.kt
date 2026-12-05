package com.aura.ai.autonomy

import com.aura.ai.coding.domain.BuildResult
import com.aura.ai.coding.domain.GitHubApiException
import com.aura.ai.coding.domain.RepositoryInfo
import com.aura.ai.coding.domain.TestResult
import com.aura.ai.coding.domain.repository.DispatchReadiness
import com.aura.ai.coding.domain.repository.ICodingRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfDevelopmentWorkspaceTest {
    private val plan = SelfDevelopmentPolicy.plan(objectiveId = 3, title = "Improve memory recall")
    private val candidateCommit = "abcdef1234567890abcdef1234567890abcdef12"

    @Test
    fun aMissingWorkspaceTargetStopsInspectionWithoutRunningAnything() = runBlocking {
        val coding = FakeCoding()

        val inspection = SelfDevelopmentWorkspace(coding).inspect("  ")

        assertTrue(inspection is SelfDevelopmentWorkspace.Inspection.Halted)
        assertEquals(0, coding.inspectCalls)
        assertEquals(0, coding.buildCalls)
        assertEquals(0, coding.testCalls)
    }

    @Test
    fun theCandidateBranchIsPinnedBeforeAnythingIsBuiltOrTested() = runBlocking {
        val coding = FakeCoding()
        val workspace = SelfDevelopmentWorkspace(coding)

        val inspection = workspace.inspect("aura/aura") as SelfDevelopmentWorkspace.Inspection.Ready
        val pinned = workspace.pinCandidate(plan, inspection.target).getOrThrow()

        assertEquals("main", inspection.repository.defaultBranch)
        assertEquals(candidateCommit, pinned)
        assertEquals(0, coding.buildCalls)
        assertEquals(0, coding.testCalls)
    }

    @Test
    fun aCandidateBranchThatDoesNotExistFailsPinningBeforeAnyBuildOrTest() = runBlocking {
        val coding = FakeCoding(missingBranch = true)
        val workspace = SelfDevelopmentWorkspace(coding)
        val inspection = workspace.inspect("aura/aura") as SelfDevelopmentWorkspace.Inspection.Ready

        val pinned = workspace.pinCandidate(plan, inspection.target)

        assertTrue(pinned.isFailure)
        assertTrue(pinned.exceptionOrNull()!!.message!!.contains("No branch named"))
        assertEquals(0, coding.buildCalls)
        assertEquals(0, coding.testCalls)
    }

    @Test
    fun buildAndTestsUseTheCandidateBranchAtItsPinnedCommit() = runBlocking {
        val coding = FakeCoding()
        val workspace = SelfDevelopmentWorkspace(coding)
        val inspection = workspace.inspect("aura/aura") as SelfDevelopmentWorkspace.Inspection.Ready

        val build = workspace.runCandidateBuild(plan, inspection.target, candidateCommit).getOrThrow()
        val tests = workspace.runCandidateTests(plan, inspection.target, candidateCommit).getOrThrow()

        assertTrue(build.success)
        assertEquals("5/5 passed, 0 failed, 0 skipped", tests.summary())
        // The default branch is never substituted for the candidate.
        assertEquals(plan.branch, coding.buildRef)
        assertEquals(plan.branch, coding.testRef)
        assertEquals(candidateCommit, coding.buildSha)
        assertEquals(candidateCommit, coding.testSha)
    }

    @Test
    fun aToolFailureIsReportedAsAFailedResultInsteadOfAnException() = runBlocking {
        val coding = FakeCoding(
            build = Result.failure(UnsupportedOperationException("Remote builds are not configured.")),
            tests = Result.failure(UnsupportedOperationException("Remote tests are not configured.")),
        )
        val workspace = SelfDevelopmentWorkspace(coding)
        val inspection = workspace.inspect("aura/aura") as SelfDevelopmentWorkspace.Inspection.Ready

        val build = workspace.runCandidateBuild(plan, inspection.target, candidateCommit)
        val tests = workspace.runCandidateTests(plan, inspection.target, candidateCommit)

        assertTrue(build.isFailure)
        assertTrue(build.exceptionOrNull()!!.message!!.contains("Remote builds"))
        assertTrue(tests.isFailure)
    }

    @Test
    fun aPreflightFailureIsReportedWithNoBuildOrTestDispatched() = runBlocking {
        val coding = FakeCoding(
            preflight = Result.failure(
                IllegalStateException(
                    "This run did not start: the saved token has no 'repo' scope; add it in Settings.",
                ),
            ),
        )
        val workspace = SelfDevelopmentWorkspace(coding)
        val inspection = workspace.inspect("aura/aura") as SelfDevelopmentWorkspace.Inspection.Ready

        val readiness = workspace.preflight(plan, inspection.target)

        assertTrue(readiness.isFailure)
        assertTrue(readiness.exceptionOrNull()!!.message!!.contains("no 'repo' scope"))
        assertEquals(0, coding.buildCalls)
        assertEquals(0, coding.testCalls)
    }

    @Test
    fun invalidTargetsAreRejectedBeforeNetworkAccess() {
        assertTrue(SelfDevelopmentTarget.parse("").isFailure)
        assertTrue(SelfDevelopmentTarget.parse("just-a-name").isFailure)
        assertTrue(SelfDevelopmentTarget.parse("owner/repo/extra").isFailure)
        assertEquals("aura", SelfDevelopmentTarget.parse("aura/aura.git").getOrThrow().repo)
    }

    private class FakeCoding(
        private val defaultBranch: String = "main",
        private val build: Result<BuildResult> = Result.success(
            BuildResult(true, "ok", emptyList(), emptyList(), 100),
        ),
        private val tests: Result<TestResult> = Result.success(
            TestResult(true, 5, 5, 0, 0, "ok", 100),
        ),
        private val missingBranch: Boolean = false,
        private val preflight: Result<DispatchReadiness> = Result.success(
            DispatchReadiness("aura/self-dev-3", "abcdef1234567890abcdef1234567890abcdef12", "Unit tests", "Android build"),
        ),
    ) : ICodingRepository {
        var inspectCalls = 0
        var buildCalls = 0
        var testCalls = 0
        var buildRef: String? = null
        var testRef: String? = null
        var buildSha: String? = null
        var testSha: String? = null

        override suspend fun inspectRepository(owner: String, repo: String): Result<RepositoryInfo> {
            inspectCalls++
            return Result.success(RepositoryInfo(owner, repo, "https://github.com/$owner/$repo", defaultBranch))
        }

        override suspend fun preflightVerification(
            owner: String,
            repo: String,
            ref: String,
        ): Result<DispatchReadiness> = preflight

        override suspend fun resolveCommit(owner: String, repo: String, ref: String): Result<String> =
            if (missingBranch) {
                // What the real repository throws when GitHub cannot resolve the branch.
                Result.failure(GitHubApiException(404, message = "No branch named '$ref'"))
            } else {
                Result.success("abcdef1234567890abcdef1234567890abcdef12")
            }

        override suspend fun buildProject(
            owner: String,
            repo: String,
            ref: String?,
            expectedCommitSha: String?,
            freshRun: Boolean,
        ): Result<BuildResult> {
            buildCalls++
            buildRef = ref
            buildSha = expectedCommitSha
            return build
        }

        override suspend fun runTests(
            owner: String,
            repo: String,
            ref: String?,
            expectedCommitSha: String?,
            freshRun: Boolean,
        ): Result<TestResult> {
            testCalls++
            testRef = ref
            testSha = expectedCommitSha
            return tests
        }

        override suspend fun readFile(owner: String, repo: String, path: String, branch: String): Result<String> =
            Result.failure(UnsupportedOperationException())

        override suspend fun createFile(owner: String, repo: String, path: String, content: String, message: String, branch: String): Result<Boolean> =
            Result.failure(UnsupportedOperationException())

        override suspend fun modifyFile(owner: String, repo: String, path: String, content: String, message: String, branch: String): Result<Boolean> =
            Result.failure(UnsupportedOperationException())

        override suspend fun deleteFile(owner: String, repo: String, path: String, message: String, branch: String): Result<Boolean> =
            Result.failure(UnsupportedOperationException())

        override suspend fun getGitStatus(owner: String, repo: String): Result<String> =
            Result.failure(UnsupportedOperationException())

        override suspend fun getGitDiff(owner: String, repo: String, ref1: String, ref2: String): Result<String> =
            Result.failure(UnsupportedOperationException())
    }
}

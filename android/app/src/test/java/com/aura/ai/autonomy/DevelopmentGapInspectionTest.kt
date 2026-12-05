package com.aura.ai.autonomy

import com.aura.ai.coding.domain.BuildResult
import com.aura.ai.coding.domain.RepositoryInfo
import com.aura.ai.coding.domain.TestResult
import com.aura.ai.coding.domain.repository.DispatchReadiness
import com.aura.ai.coding.domain.repository.ICodingRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DevelopmentGapInspectionTest {
    @Test
    fun markersInFilesItActuallyReadBecomeOpenMarkerSignals() = runBlocking {
        val coding = ReadOnlyCoding(
            files = mapOf(
                "README.md" to "# Aura\nTODO: document the build workflow\n",
                "docs/TODO.md" to "FIXME: remove the stub\n",
            ),
        )

        val report = DevelopmentGapInspection(coding).inspect("acme/app")

        assertEquals(2, report.signals.size)
        assertTrue(report.signals.all { it.kind == DevelopmentGapPolicy.SignalKind.OPEN_MARKER })
        assertEquals(setOf("README.md", "docs/TODO.md"), report.signals.mapNotNull { it.path }.toSet())
        assertTrue(report.summary.contains("read 2/${DevelopmentGapInspection.INSPECTION_PATHS.size} file(s)"))
        // The pass is read-only: nothing was dispatched or written.
        assertEquals(0, coding.dispatchCalls)
        assertEquals(0, coding.writeCalls)
    }

    @Test
    fun aCandidateBranchGitHubCannotResolveBecomesAnUnverifiedCandidateGap() = runBlocking {
        val coding = ReadOnlyCoding(files = emptyMap(), missingBranch = true)

        val report = DevelopmentGapInspection(coding)
            .inspect("acme/app", candidateBranch = "aura/self-dev-1-improve-memory")

        val gap = report.signals.single()
        assertEquals(DevelopmentGapPolicy.SignalKind.UNVERIFIED_CANDIDATE, gap.kind)
        assertTrue(gap.detail.contains("could not be resolved"))
        assertTrue(report.summary.contains("candidate branch"))
    }

    @Test
    fun anUnreadableWorkspaceProducesNoSignalsInsteadOfInventingWork() = runBlocking {
        val blank = DevelopmentGapInspection(ReadOnlyCoding(files = emptyMap())).inspect("  ")
        assertTrue(blank.signals.isEmpty())
        assertTrue(blank.summary.contains("No self-development workspace"))

        val unreadable = DevelopmentGapInspection(ReadOnlyCoding(files = emptyMap(), readable = false))
            .inspect("acme/app")
        assertTrue(unreadable.signals.isEmpty())
        assertTrue(unreadable.summary.contains("could not read"))
    }

    private class ReadOnlyCoding(
        private val files: Map<String, String>,
        private val missingBranch: Boolean = false,
        private val readable: Boolean = true,
    ) : ICodingRepository {
        var dispatchCalls = 0
        var writeCalls = 0

        override suspend fun inspectRepository(owner: String, repo: String): Result<RepositoryInfo> =
            if (readable) {
                Result.success(RepositoryInfo(owner, repo, "https://github.com/$owner/$repo", "main"))
            } else {
                Result.failure(IllegalStateException("GitHub rejected the read (HTTP 404)."))
            }

        override suspend fun readFile(owner: String, repo: String, path: String, branch: String): Result<String> =
            files[path]?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("No such file on '$branch'."))

        override suspend fun preflightVerification(
            owner: String,
            repo: String,
            ref: String,
        ): Result<DispatchReadiness> = Result.success(
            DispatchReadiness(ref, "abcdef1234567890abcdef1234567890abcdef12", "Unit tests", "Android build"),
        )

        override suspend fun resolveCommit(owner: String, repo: String, ref: String): Result<String> =
            if (missingBranch) {
                Result.failure(IllegalStateException("No branch named '$ref'"))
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
            dispatchCalls++
            return Result.failure(UnsupportedOperationException())
        }

        override suspend fun runTests(
            owner: String,
            repo: String,
            ref: String?,
            expectedCommitSha: String?,
            freshRun: Boolean,
        ): Result<TestResult> {
            dispatchCalls++
            return Result.failure(UnsupportedOperationException())
        }

        override suspend fun createFile(owner: String, repo: String, path: String, content: String, message: String, branch: String): Result<Boolean> {
            writeCalls++
            return Result.failure(UnsupportedOperationException())
        }

        override suspend fun modifyFile(owner: String, repo: String, path: String, content: String, message: String, branch: String): Result<Boolean> {
            writeCalls++
            return Result.failure(UnsupportedOperationException())
        }

        override suspend fun deleteFile(owner: String, repo: String, path: String, message: String, branch: String): Result<Boolean> {
            writeCalls++
            return Result.failure(UnsupportedOperationException())
        }

        override suspend fun getGitStatus(owner: String, repo: String): Result<String> =
            Result.failure(UnsupportedOperationException())

        override suspend fun getGitDiff(owner: String, repo: String, ref1: String, ref2: String): Result<String> =
            Result.failure(UnsupportedOperationException())
    }
}

package com.aura.ai.autonomy

import com.aura.ai.coding.domain.BuildResult
import com.aura.ai.coding.domain.RepositoryInfo
import com.aura.ai.coding.domain.TestResult
import com.aura.ai.coding.domain.repository.DispatchReadiness
import com.aura.ai.coding.domain.repository.ICodingRepository
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/** A saved "owner/repository" pair for the isolated self-development workspace. */
data class SelfDevelopmentTarget(val owner: String, val repo: String) {
    companion object {
        private val SEGMENT = Regex("[A-Za-z0-9_.-]+")

        fun parse(raw: String): Result<SelfDevelopmentTarget> = runCatching {
            val value = raw.trim().removeSuffix(".git")
            val parts = value.split('/')
            require(parts.size == 2 && parts.all { it.isNotBlank() && it != "." && it != ".." }) {
                "Save the self-development workspace as owner/repository."
            }
            require(parts[0].matches(SEGMENT) && parts[1].matches(SEGMENT)) {
                "The self-development workspace must be a plain GitHub owner/repository name."
            }
            SelfDevelopmentTarget(parts[0], parts[1])
        }
    }
}

/**
 * Runs an approved self-development objective through the existing coding repository:
 * read-only inspection, then build and test of the **candidate review branch's exact
 * commit**. A missing branch, a moved branch or a failed run is reported as blocked with
 * the reason, never as success, and nothing is written, merged or deployed here.
 *
 * The work is exposed one primitive at a time so [SelfDevelopmentRunner] can checkpoint each
 * real result in the durable run record before moving to the next step. There is no
 * sequential shortcut: a step that never ran cannot be reported as recorded.
 */
@Singleton
class SelfDevelopmentWorkspace @Inject constructor(
    private val coding: ICodingRepository,
) {
    /** The result of the read-only inspection stage, or the concrete reason it cannot run. */
    sealed interface Inspection {
        data class Ready(
            val target: SelfDevelopmentTarget,
            val repository: RepositoryInfo,
        ) : Inspection

        data class Halted(val reason: String) : Inspection
    }

    suspend fun inspect(rawTarget: String): Inspection {
        val target = SelfDevelopmentTarget.parse(rawTarget).getOrElse {
            return Inspection.Halted(
                "No self-development coding workspace is configured. Save a GitHub owner/repository " +
                    "in the mission dashboard before approving build and test work.",
            )
        }
        val repository = coding.inspectRepository(target.owner, target.repo).getOrElse { failure ->
            return Inspection.Halted(
                "Aura could not read the self-development workspace: ${failure.message ?: "unknown error"}",
            )
        }
        return Inspection.Ready(target, repository)
    }

    /**
     * Checks, without dispatching anything, that the candidate branch resolves and that the
     * repository really has an active dispatchable test and build workflow the saved token may
     * start. The runner calls this before it creates or resumes a run, so a missing workflow,
     * branch or scope is one explained stop instead of a failed dispatch loop.
     */
    suspend fun preflight(
        plan: SelfDevelopmentPolicy.Plan,
        target: SelfDevelopmentTarget,
    ): Result<DispatchReadiness> = runTool {
        coding.preflightVerification(target.owner, target.repo, plan.branch).getOrThrow()
    }

    /** Pins the candidate commit before anything is built or tested, so a moving branch is caught. */
    suspend fun pinCandidate(
        plan: SelfDevelopmentPolicy.Plan,
        target: SelfDevelopmentTarget,
    ): Result<String> = coding.resolveCommit(target.owner, target.repo, plan.branch)

    /**
     * Builds the pinned candidate. A run for that commit is reused unless [freshRun] is set, in
     * which case the owner has asked for a new run for this commit.
     */
    suspend fun runCandidateBuild(
        plan: SelfDevelopmentPolicy.Plan,
        target: SelfDevelopmentTarget,
        candidateCommit: String,
        freshRun: Boolean = false,
    ): Result<BuildResult> = runTool {
        coding.buildProject(
            owner = target.owner,
            repo = target.repo,
            ref = plan.branch,
            expectedCommitSha = candidateCommit,
            freshRun = freshRun,
        ).getOrThrow()
    }

    /** Tests the pinned candidate, reusing its run unless the owner asked for a [freshRun]. */
    suspend fun runCandidateTests(
        plan: SelfDevelopmentPolicy.Plan,
        target: SelfDevelopmentTarget,
        candidateCommit: String,
        freshRun: Boolean = false,
    ): Result<TestResult> = runTool {
        coding.runTests(
            owner = target.owner,
            repo = target.repo,
            ref = plan.branch,
            expectedCommitSha = candidateCommit,
            freshRun = freshRun,
        ).getOrThrow()
    }

    private suspend fun <T> runTool(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Result.failure(error)
    }
}

/** Keeps the recorded test result readable in the same shape everywhere it is reported. */
internal fun TestResult.summary(): String =
    "$passedTests/$totalTests passed, $failedTests failed, $skippedTests skipped"

/**
 * Names the GitHub run a checkpointed result came from, so re-reading the record shows which
 * run proved it and a later attempt can reuse that run instead of dispatching again.
 */
internal fun runReference(runId: Long?, runUrl: String): String = when {
    runId != null && runUrl.isNotBlank() -> " (run $runId: $runUrl)"
    runId != null -> " (run $runId)"
    runUrl.isNotBlank() -> " ($runUrl)"
    else -> ""
}

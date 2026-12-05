package com.aura.ai.autonomy

import com.aura.ai.coding.domain.FailureClass
import com.aura.ai.coding.domain.FailureClassifier
import com.aura.ai.data.local.entity.ActivityKind
import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunStatus
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs — or resumes — one owner-approved self-development verification.
 *
 * The steps are fixed and ordered: inspect the workspace, pin the candidate branch's exact
 * commit, test that commit, build that commit, then record the combined evidence. Each
 * result is written to [SelfDevelopmentLedger] the moment it exists, and a resumed run
 * skips the steps already recorded, so a killed process continues at the step it reached
 * instead of re-dispatching paid work for the same commit.
 *
 * Only one attempt may work on an objective at a time. Before any paid step the runner takes
 * the run's lease with [SelfDevelopmentLedger.claim]; a concurrent WorkManager cycle or the
 * owner's own action then gets [Outcome.InProgress] instead of dispatching a duplicate run.
 * The lease is renewed before each expensive step, and losing it stops the attempt without
 * writing anything.
 *
 * Nothing here writes, merges or deploys code; it only reads a candidate branch, builds it
 * and runs its tests. A run is reported Verified only through
 * [SelfDevelopmentRunPolicy.verified], which requires the pinned commit and both results.
 */
@Singleton
class SelfDevelopmentRunner @Inject constructor(
    private val ledger: SelfDevelopmentLedger,
    private val workspace: SelfDevelopmentWorkspace,
) {
    sealed interface Outcome {
        data class Verified(val evidence: String) : Outcome

        /**
         * The run stopped on a recorded reason and will not continue on its own.
         *
         * [gap] names the development gap this observation proves, or null when the stop was
         * an input, permission or tooling problem rather than evidence about the code.
         */
        data class Blocked(
            val reason: String,
            val gap: DevelopmentGapPolicy.SignalKind? = null,
            /**
             * True when the run never started because its inputs were not ready (workspace,
             * branch, workflow, token). Nothing was attempted, so the objective can go back to
             * awaiting approval and be retried once the owner fixes the input.
             */
            val retryable: Boolean = false,
        ) : Outcome

        /**
         * Another attempt already owns this objective's run, so this call did nothing.
         *
         * The objective is deliberately left untouched: the owning attempt is still working on
         * it, and changing its state here would either duplicate the work or strand it.
         */
        data class InProgress(val reason: String) : Outcome
    }

    suspend fun run(
        objectiveId: Long,
        plan: SelfDevelopmentPolicy.Plan,
        rawTarget: String,
        ownerApproved: Boolean,
        now: () -> Long = { System.currentTimeMillis() },
    ): Outcome {
        if (!ownerApproved) {
            return Outcome.Blocked(
                "Owner approval is required before Aura builds or tests self-development work.",
            )
        }

        val existing = ledger.run(objectiveId)
        // The owner's override travels in the record, so an attempt resumed after a restart still
        // dispatches its own CI run instead of reusing the failed or cancelled run for the commit.
        val freshRun = existing?.freshVerification == true
        // A finished run is replayed from its durable record. This is what makes a process
        // death between "verified" and the objective update harmless: the next cycle reads
        // the same verified evidence instead of re-running anything.
        existing?.let { finished -> finishedOutcome(finished, plan)?.let { return it } }

        // Input checks happen before a run record exists: a workspace, branch, workflow or token
        // problem must not spend one of the run's starts, and it must stay retryable once fixed.
        val inspection = workspace.inspect(rawTarget)
        if (inspection is SelfDevelopmentWorkspace.Inspection.Halted) {
            return Outcome.Blocked(inspection.reason, retryable = true)
        }
        val ready = inspection as SelfDevelopmentWorkspace.Inspection.Ready
        if (!SelfDevelopmentPolicy.isIsolated(plan, ready.repository.defaultBranch)) {
            return Outcome.Blocked(
                "Self-development work must stay on an isolated '${SelfDevelopmentPolicy.BRANCH_PREFIX}-' " +
                    "branch; the default branch is never modified automatically.",
            )
        }
        // Proves the candidate branch, a dispatchable test and build workflow, and the token
        // scope before anything is dispatched, so a misconfiguration is one explained stop.
        val readiness = workspace.preflight(plan, ready.target)
        if (readiness.isFailure) {
            return Outcome.Blocked(
                reason = readiness.exceptionOrNull()?.message
                    ?: "The remote build and test setup could not be checked, so this run did not start.",
                retryable = true,
            )
        }

        // One lease per attempt. This is the single place that decides who may work on the run:
        // an overlapping cycle or a second owner action gets Busy and does nothing.
        var run = when (
            val claimed = ledger.claim(
                objectiveId,
                plan.branch,
                plan.capability,
                "attempt-${UUID.randomUUID()}",
                now(),
            )
        ) {
            is SelfDevelopmentLedger.Claim.Busy -> return Outcome.InProgress(
                "Another attempt already owns the verification run for objective $objectiveId, so this " +
                    "call left it alone instead of dispatching a duplicate CI run.",
            )
            is SelfDevelopmentLedger.Claim.Acquired -> claimed.run
        }
        // The run can reach a terminal state while this attempt is still in the read-only
        // preflight. The claim then lands on a finished row, and restarting it would both throw
        // (a finished run is never restarted) and overwrite real evidence, so replay it instead.
        finishedOutcome(run, plan)?.let { return it }
        if (existing != null) {
            if (!SelfDevelopmentRunPolicy.canStart(run)) {
                return stop(
                    run,
                    gap = null,
                    reason = "This run was started ${run.starts} time(s) without finishing, so it was " +
                        "blocked instead of restarting forever.",
                    failure = FailureClass.INFRASTRUCTURE,
                    now = now,
                )
            }
            run = ledger.resume(run, now()) ?: return lostLease(objectiveId)
        }

        if (run.candidateSha.isNullOrBlank()) {
            // Pinning writes the record, so the lease must still be ours before that write.
            run = ledger.renew(run, now()) ?: return lostLease(objectiveId)
            val pinned = workspace.pinCandidate(plan, ready.target)
            if (pinned.isFailure) {
                val failure = FailureClassifier.of(pinned.exceptionOrNull())
                return stop(
                    run,
                    gap = if (failure == FailureClass.CONFIGURATION) {
                        DevelopmentGapPolicy.SignalKind.UNVERIFIED_CANDIDATE
                    } else {
                        null
                    },
                    reason = "Candidate branch '${plan.branch}' could not be pinned " +
                        "(${failure.label}): ${pinned.exceptionOrNull()?.message ?: "unknown error"}. " +
                        if (failure == FailureClass.CONFIGURATION) {
                            "Aura only verifies code that exists on the review branch, so create that branch " +
                                "with a proposed change before approving."
                        } else {
                            "Nothing was dispatched, and this is not a verdict on the change."
                        },
                    failure = failure,
                    now = now,
                )
            }
            run = ledger.pin(run, pinned.getOrThrow(), now()) ?: return lostLease(objectiveId)
        }
        val commit = run.candidateSha?.trim().orEmpty()
        if (commit.isBlank()) {
            return stop(
                run,
                gap = null,
                reason = "The pinned candidate commit is missing, so no build or test could prove which code ran.",
                failure = FailureClass.API_ERROR,
                now = now,
            )
        }

        if (run.testResult.isBlank()) {
            run = ledger.renew(run, now()) ?: return lostLease(objectiveId)
            val tests = withInfrastructureRetry {
                workspace.runCandidateTests(plan, ready.target, commit, freshRun = freshRun)
            }
            if (tests.isFailure) {
                val failure = FailureClassifier.of(tests.exceptionOrNull())
                return stop(
                    run,
                    gap = null,
                    reason = "Tests could not run (${failure.label}): " +
                        "${tests.exceptionOrNull()?.message ?: "unknown error"}. " +
                        if (failure.retryableAutomatically) {
                            "Aura retried this once; it is still not a verdict on the change."
                        } else {
                            "This is a tooling problem, not a verdict on the change."
                        },
                    failure = failure,
                    now = now,
                )
            }
            val result = tests.getOrThrow()
            when {
                result.failedTests > 0 -> return stop(
                    run,
                    gap = DevelopmentGapPolicy.SignalKind.TESTS_FAILED,
                    reason = "${result.failedTests} test(s) failed at ${commit.take(12)}; the change is not verified.",
                    failure = result.failureClass ?: FailureClass.CODE,
                    now = now,
                )
                !result.success -> {
                    val failure = result.failureClass ?: FailureClass.CODE
                    return stop(
                        run,
                        gap = if (failure.blamesTheCode) DevelopmentGapPolicy.SignalKind.TESTS_FAILED else null,
                        reason = "The test run produced no pass: ${failure.label}. " +
                            if (failure.blamesTheCode) {
                                "The change is not verified."
                            } else {
                                "This is not a verdict on the change."
                            },
                        failure = failure,
                        now = now,
                    )
                }
                result.totalTests <= 0 -> return stop(
                    run,
                    gap = DevelopmentGapPolicy.SignalKind.NO_TESTS,
                    reason = "No tests ran, so the change has no verification evidence.",
                    failure = FailureClass.CONFIGURATION,
                    now = now,
                )
                else -> run = ledger.recordTests(
                    run,
                    "${result.summary()} at ${commit.take(12)}${runReference(result.runId, result.runUrl)}",
                    now(),
                ) ?: return lostLease(objectiveId)
            }
        }

        if (run.buildResult.isBlank()) {
            run = ledger.renew(run, now()) ?: return lostLease(objectiveId)
            val built = withInfrastructureRetry {
                workspace.runCandidateBuild(plan, ready.target, commit, freshRun = freshRun)
            }
            if (built.isFailure) {
                val failure = FailureClassifier.of(built.exceptionOrNull())
                return stop(
                    run,
                    gap = null,
                    reason = "The build could not run (${failure.label}): " +
                        "${built.exceptionOrNull()?.message ?: "unknown error"}. " +
                        if (failure.retryableAutomatically) {
                            "Aura retried this once; it is still not a verdict on the change."
                        } else {
                            "This is a tooling problem, not a verdict on the change."
                        },
                    failure = failure,
                    now = now,
                )
            }
            val build = built.getOrThrow()
            if (!build.success) {
                val failure = build.failureClass ?: FailureClass.CODE
                return stop(
                    run,
                    gap = if (failure.blamesTheCode) DevelopmentGapPolicy.SignalKind.BUILD_FAILED else null,
                    reason = if (failure.blamesTheCode) {
                        "The build failed: " +
                            (build.errors.firstOrNull() ?: build.output.take(160).ifBlank { "no build output" })
                    } else {
                        "The build produced no pass: ${failure.label}. This is not a verdict on the change."
                    },
                    failure = failure,
                    now = now,
                )
            }
            run = ledger.recordBuild(
                run,
                "build passed in ${build.durationMs} ms on ${commit.take(12)}" +
                    runReference(build.runId, build.runUrl),
                now(),
            ) ?: return lostLease(objectiveId)
        }

        val verified = SelfDevelopmentRunPolicy.verified(run, now())
        // A finish that no longer owns the lease means another attempt took the run over between
        // the last write and here; reporting Verified would claim its work as this attempt's.
        if (!ledger.finish(verified)) return lostLease(objectiveId)
        // A verified run is measured against the previous verified run on the same capability, so
        // "improved" is a claim about recorded numbers rather than about a green status. The
        // comparison is stored durably, and the evidence text is unchanged so a replay of a
        // finished run reads the same evidence without measuring again.
        val evaluation = SelfDevelopmentEvaluationPolicy.evaluate(
            verified,
            ledger.previousVerifiedRun(verified.capability, verified.objectiveId),
        )
        ledger.record(
            kind = ActivityKind.DECISION,
            objectiveId = objectiveId,
            message = evaluation.message,
            detail = evaluation.detail,
            step = SelfDevelopmentLedger.STEP_EVALUATION,
        )
        return Outcome.Verified(SelfDevelopmentRunPolicy.evidence(verified, plan))
    }

    /**
     * A finished run is replayed from its durable record and never restarted. Null means the run
     * is still in progress and this attempt may continue with it.
     */
    private fun finishedOutcome(
        run: SelfDevelopmentRunEntity,
        plan: SelfDevelopmentPolicy.Plan,
    ): Outcome? = when (run.status) {
        SelfDevelopmentRunStatus.VERIFIED.name -> Outcome.Verified(
            SelfDevelopmentRunPolicy.evidence(run, plan),
        )
        SelfDevelopmentRunStatus.BLOCKED.name -> Outcome.Blocked(
            run.lastError.ifBlank { "The run was blocked without a recorded reason." },
            SelfDevelopmentRunPolicy.gap(run),
        )
        else -> null
    }

    /** Persists the stop so a restart reports the same reason instead of retrying the run. */
    private suspend fun stop(
        run: SelfDevelopmentRunEntity,
        gap: DevelopmentGapPolicy.SignalKind?,
        reason: String,
        failure: FailureClass = FailureClass.NONE,
        now: () -> Long,
    ): Outcome {
        val blocked = SelfDevelopmentRunPolicy.blocked(run, reason, gap, now(), failure)
        // A stop that could not be recorded belongs to a superseded attempt: the new owner's
        // record is authoritative, so this attempt reports InProgress instead of Blocked.
        if (!ledger.finish(blocked)) return lostLease(run.objectiveId)
        // The failed experiment is retained with the reason it stopped, so a later attempt starts
        // from what was observed instead of repeating the same commit unchanged.
        ledger.record(
            kind = ActivityKind.DECISION,
            objectiveId = blocked.objectiveId,
            message = SelfDevelopmentEvaluationPolicy.lessonMessage(blocked),
            detail = SelfDevelopmentEvaluationPolicy.lesson(blocked),
            step = SelfDevelopmentLedger.STEP_EVALUATION,
        )
        return Outcome.Blocked(blocked.lastError, gap)
    }

    /**
     * The lease expired mid-attempt and another attempt took the run over. Nothing is written:
     * the new owner's record is authoritative, and continuing would duplicate its work.
     */
    private fun lostLease(objectiveId: Long): Outcome = Outcome.InProgress(
        "This attempt lost the verification lease for objective $objectiveId to another attempt, so it " +
            "stopped without writing a result or dispatching another run.",
    )

    /**
     * Exactly one automatic retry, and only for a class a retry can plausibly fix. A completed
     * result is never retried, and neither is a code failure, a cancellation, a rate limit or a
     * timeout — those either repeat the same cost or need the owner to act.
     */
    private suspend fun <T> withInfrastructureRetry(block: suspend () -> Result<T>): Result<T> {
        val first = block()
        if (first.isSuccess) return first
        val failure = FailureClassifier.of(first.exceptionOrNull())
        if (!failure.retryableAutomatically) return first
        return block()
    }
}

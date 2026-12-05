package com.aura.ai.autonomy

import com.aura.ai.coding.domain.FailureClass
import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunStatus

/**
 * Pure transitions for one self-development verification run.
 *
 * This is deliberately not a stage scheduler. There is one ordered sequence of steps
 * (inspect, pin the candidate, test it, build it, record evidence) and the only durable
 * state is each step's real result, so resuming is "skip what is already stored". What is
 * kept here is only the part that must never be wrong:
 *
 * - a run can become VERIFIED only when it carries the pinned commit and both real results;
 * - a stopped run must carry a non-blank reason;
 * - a run that is restarted too often without progress becomes BLOCKED rather than looping.
 */
object SelfDevelopmentRunPolicy {
    /** Starts allowed before a run that never finishes is blocked instead of retried forever. */
    const val MAX_STARTS = 3

    /**
     * How long one attempt may hold a run without renewing it.
     *
     * The lease is renewed between steps, never during one, so it must exceed the longest single
     * step: one workflow wait, which is 15 minutes in production. The cost is a bounded recovery
     * delay after a hard kill — the run's recorded work is kept, so nothing is re-spent, but the
     * next attempt can only take the run over once the dead attempt's lease expires.
     */
    const val LEASE_MS = 20 * 60 * 1000L

    /** Tool attempts per step when the tool itself could not run; a real result is never retried. */
    const val TOOL_ATTEMPTS = 3

    const val MAX_DETAIL_CHARS = 4_000

    /**
     * A fresh run. When [leaseOwner] is given the record is created already leased, so the insert
     * that creates the run is also the statement that grants the attempt its claim.
     */
    fun begin(
        objectiveId: Long,
        branch: String,
        capability: String,
        now: Long = System.currentTimeMillis(),
        leaseOwner: String? = null,
    ): SelfDevelopmentRunEntity = SelfDevelopmentRunEntity(
        objectiveId = objectiveId,
        branch = branch,
        capability = capability,
        status = SelfDevelopmentRunStatus.RUNNING.name,
        starts = 1,
        leaseOwner = leaseOwner,
        leaseUntil = leaseOwner?.let { now + LEASE_MS },
        startedAt = now,
        updatedAt = now,
    )

    fun canStart(run: SelfDevelopmentRunEntity): Boolean = run.starts < MAX_STARTS

    /** Counts one more start of an unfinished run; the recorded results are left untouched. */
    fun restart(run: SelfDevelopmentRunEntity, now: Long = System.currentTimeMillis()): SelfDevelopmentRunEntity {
        require(run.status == SelfDevelopmentRunStatus.RUNNING.name) {
            "A finished run (${run.status}) is never restarted."
        }
        return run.copy(starts = run.starts + 1, updatedAt = now)
    }

    /** Extends the lease of the attempt that owns the run; only that attempt is allowed to. */
    fun renewed(
        run: SelfDevelopmentRunEntity,
        until: Long,
        now: Long = System.currentTimeMillis(),
    ): SelfDevelopmentRunEntity = run.copy(leaseUntil = until, updatedAt = now)

    /**
     * Clears the lease of a finished run, so it never looks busy and the owner's fresh-run
     * override can start at once instead of waiting for a dead attempt's lease to expire.
     */
    fun released(
        run: SelfDevelopmentRunEntity,
        now: Long = System.currentTimeMillis(),
    ): SelfDevelopmentRunEntity = run.copy(leaseOwner = null, leaseUntil = null, updatedAt = now)

    fun withCandidate(
        run: SelfDevelopmentRunEntity,
        sha: String,
        now: Long = System.currentTimeMillis(),
    ): SelfDevelopmentRunEntity {
        require(sha.isNotBlank()) { "A candidate commit must be identified before it is tested." }
        return run.copy(candidateSha = sha.trim(), updatedAt = now)
    }

    fun withTests(
        run: SelfDevelopmentRunEntity,
        detail: String,
        now: Long = System.currentTimeMillis(),
    ): SelfDevelopmentRunEntity {
        require(detail.isNotBlank()) { "A test result cannot be recorded without its detail." }
        return run.copy(testResult = detail.take(MAX_DETAIL_CHARS), updatedAt = now)
    }

    fun withBuild(
        run: SelfDevelopmentRunEntity,
        detail: String,
        now: Long = System.currentTimeMillis(),
    ): SelfDevelopmentRunEntity {
        require(detail.isNotBlank()) { "A build result cannot be recorded without its detail." }
        return run.copy(buildResult = detail.take(MAX_DETAIL_CHARS), updatedAt = now)
    }

    /**
     * Marks a run VERIFIED. This is the one place a self-development result is accepted, and
     * it refuses to do so without the pinned commit and both real results.
     */
    fun verified(run: SelfDevelopmentRunEntity, now: Long = System.currentTimeMillis()): SelfDevelopmentRunEntity {
        require(!run.candidateSha.isNullOrBlank() && run.testResult.isNotBlank() && run.buildResult.isNotBlank()) {
            "A run cannot be verified without a pinned commit, real test results and a real build result."
        }
        return run.copy(
            status = SelfDevelopmentRunStatus.VERIFIED.name,
            lastError = "",
            gapKind = null,
            failureKind = null,
            updatedAt = now,
            finishedAt = now,
        )
    }

    fun blocked(
        run: SelfDevelopmentRunEntity,
        reason: String,
        gap: DevelopmentGapPolicy.SignalKind? = null,
        now: Long = System.currentTimeMillis(),
        failure: FailureClass = FailureClass.NONE,
    ): SelfDevelopmentRunEntity {
        require(reason.isNotBlank()) { "A stopped run must record the reason it stopped." }
        return run.copy(
            status = SelfDevelopmentRunStatus.BLOCKED.name,
            lastError = reason.take(MAX_DETAIL_CHARS),
            gapKind = gap?.name,
            failureKind = failure.takeIf { it != FailureClass.NONE }?.name,
            updatedAt = now,
            finishedAt = now,
        )
    }

    /**
     * Re-opens a blocked run because the owner asked for a new CI run for the same commit, so a
     * failed or cancelled run is not permanently final.
     *
     * The pinned commit and any result already recorded are kept — they are real evidence about
     * that commit — while the stop reason, gap and finish time are cleared so the run continues.
     * The start budget restarts because this attempt was requested by the owner, not by a retry
     * loop; without that a run that already spent its starts could never carry out the override.
     */
    fun reopenForFreshVerification(
        run: SelfDevelopmentRunEntity,
        now: Long = System.currentTimeMillis(),
    ): SelfDevelopmentRunEntity {
        require(run.status == SelfDevelopmentRunStatus.BLOCKED.name) {
            "Only a blocked run can be re-opened for a fresh CI run (this one is ${run.status})."
        }
        return run.copy(
            status = SelfDevelopmentRunStatus.RUNNING.name,
            freshVerification = true,
            lastError = "",
            gapKind = null,
            failureKind = null,
            finishedAt = null,
            starts = 0,
            // The owner is taking the run over, so a lease left behind by a killed attempt must
            // not make the override wait for it to expire.
            leaseOwner = null,
            leaseUntil = null,
            updatedAt = now,
        )
    }

    /** Recorded gap, if the stop was an observation about the code rather than about tooling. */
    fun gap(run: SelfDevelopmentRunEntity): DevelopmentGapPolicy.SignalKind? =
        run.gapKind?.let { name -> runCatching { DevelopmentGapPolicy.SignalKind.valueOf(name) }.getOrNull() }

    fun evidence(run: SelfDevelopmentRunEntity, plan: SelfDevelopmentPolicy.Plan): String =
        SelfDevelopmentPolicy.evidence(
            plan = plan,
            candidateCommit = run.candidateSha,
            buildDetail = run.buildResult,
            testDetail = run.testResult,
        )

    /** Human-readable state for the dashboard and the activity log. */
    fun progress(run: SelfDevelopmentRunEntity?): String {
        if (run == null) return "No durable verification run yet."
        val steps = buildList {
            add(if (run.candidateSha.isNullOrBlank()) "candidate not pinned" else "candidate ${run.candidateSha.take(12)}")
            add(if (run.testResult.isBlank()) "tests not run" else "tests recorded")
            add(if (run.buildResult.isBlank()) "build not run" else "build recorded")
        }
        return when (run.status) {
            SelfDevelopmentRunStatus.VERIFIED.name -> "Verified at ${run.candidateSha?.take(12)}; ${steps.joinToString("; ")}."
            SelfDevelopmentRunStatus.BLOCKED.name ->
                "Blocked: ${run.lastError.ifBlank { "no reason recorded" }} (${steps.joinToString("; ")})."
            else -> "Running (start ${run.starts}/$MAX_STARTS): ${steps.joinToString("; ")}."
        }
    }
}

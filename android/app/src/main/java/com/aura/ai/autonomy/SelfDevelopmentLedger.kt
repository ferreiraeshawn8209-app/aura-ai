package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.ActivityKind
import com.aura.ai.data.local.entity.AutonomousActivityEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunStatus
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Durable record of self-development work: one checkpointed run per objective, plus the
 * append-only activity log.
 *
 * It does no model, network or code work. The runner owns the ordered steps and writes each
 * real result here as soon as it has it; a restart therefore resumes from the last recorded
 * result instead of from a lease.
 *
 * Ownership of a run is a lease in the database, not a lock in memory. [claim] is the only way
 * to start work on a run, and every write after it is owner-checked, so overlapping WorkManager
 * cycles and owner-triggered executions cannot both verify the same objective, and an attempt
 * whose lease was taken over cannot record a result into the new attempt's row.
 */
@Singleton
class SelfDevelopmentLedger @Inject constructor(
    private val store: SelfDevelopmentRunStore,
) {
    /** The outcome of asking to own a run: either this attempt owns it, or another one does. */
    sealed interface Claim {
        data class Acquired(val run: SelfDevelopmentRunEntity) : Claim

        /** Another attempt holds a live lease; this caller must not touch the run. */
        object Busy : Claim
    }

    suspend fun run(objectiveId: Long): SelfDevelopmentRunEntity? = store.runFor(objectiveId)

    /**
     * The newest verified run on [capability] other than [excludingObjectiveId]; the measured
     * baseline a finished run is compared against. Null for the capability's first verified run.
     */
    suspend fun previousVerifiedRun(
        capability: String,
        excludingObjectiveId: Long,
    ): SelfDevelopmentRunEntity? = store.previousVerifiedRun(capability, excludingObjectiveId)

    /**
     * Takes exclusive ownership of an objective's run, creating the record if this is the first
     * attempt. Two execution paths — a WorkManager cycle, the owner's approval or retry, or two
     * overlapping cycles — can call this at the same time; exactly one gets [Claim.Acquired] and
     * the others get [Claim.Busy] without touching the record.
     *
     * The claim is an expiring lease, so it survives a process kill: the dead attempt's lease
     * expires and the next attempt takes the run over with every recorded result intact.
     */
    suspend fun claim(
        objectiveId: Long,
        branch: String,
        capability: String,
        owner: String,
        now: Long = System.currentTimeMillis(),
    ): Claim {
        if (store.runFor(objectiveId) == null) {
            val begun = SelfDevelopmentRunPolicy.begin(
                objectiveId,
                branch,
                capability,
                now,
                leaseOwner = owner,
            )
            val id = store.insertRun(begun)
            if (id > 0) {
                record(
                    kind = ActivityKind.ACTION,
                    objectiveId = objectiveId,
                    message = "Started a verification run on '$branch' (start 1/" +
                        "${SelfDevelopmentRunPolicy.MAX_STARTS}).",
                    step = STEP_RUN,
                )
                return Claim.Acquired(begun.copy(id = id))
            }
            // Another attempt inserted the row between the read and the insert. Fall through to
            // the atomic claim, which decides which of the two owns it now.
        }
        val row = store.runFor(objectiveId) ?: return Claim.Busy
        val until = now + SelfDevelopmentRunPolicy.LEASE_MS
        if (store.claimRun(row.id, owner, until, now) != 1) return Claim.Busy
        return Claim.Acquired(
            store.runFor(objectiveId) ?: row.copy(leaseOwner = owner, leaseUntil = until, updatedAt = now),
        )
    }

    /**
     * Extends this attempt's lease before an expensive step. A null result means the lease is no
     * longer ours — it expired and another attempt took the run over — so the caller must stop
     * without writing a result or dispatching another run.
     */
    suspend fun renew(
        run: SelfDevelopmentRunEntity,
        now: Long = System.currentTimeMillis(),
    ): SelfDevelopmentRunEntity? {
        val owner = run.leaseOwner ?: return null
        val until = now + SelfDevelopmentRunPolicy.LEASE_MS
        if (store.renewRunLease(run.id, owner, until, now) != 1) return null
        return SelfDevelopmentRunPolicy.renewed(run, until, now)
    }

    /** Counts one more start of an unfinished run; null when the lease is no longer ours. */
    suspend fun resume(
        run: SelfDevelopmentRunEntity,
        now: Long = System.currentTimeMillis(),
    ): SelfDevelopmentRunEntity? {
        val owner = run.leaseOwner ?: return null
        val resumed = SelfDevelopmentRunPolicy.restart(run, now)
        if (store.resumeRunIfOwned(run.id, owner, resumed.starts, now) != 1) return null
        record(
            kind = ActivityKind.RECOVERY,
            objectiveId = run.objectiveId,
            message = "Resuming the verification run (start ${resumed.starts}/" +
                "${SelfDevelopmentRunPolicy.MAX_STARTS}); recorded work is reused instead of repeated.",
            detail = SelfDevelopmentRunPolicy.progress(resumed),
            step = STEP_RUN,
        )
        return resumed
    }

    /**
     * Re-opens a blocked run at the owner's request so the same pinned commit is verified by a
     * new CI run. The earlier stop stays in the activity log; only the record is cleared.
     *
     * This is the one unconditional write: the owner is deliberately taking the run over, so it
     * also clears any lease a dead attempt left behind.
     */
    suspend fun reopenForFreshVerification(
        run: SelfDevelopmentRunEntity,
        now: Long = System.currentTimeMillis(),
    ): SelfDevelopmentRunEntity {
        val reopened = SelfDevelopmentRunPolicy.reopenForFreshVerification(run, now)
        store.updateRun(reopened)
        record(
            kind = ActivityKind.DECISION,
            objectiveId = run.objectiveId,
            message = "Owner asked for a fresh CI run; the existing run for this commit is not reused.",
            detail = "Previous stop: ${run.lastError}",
            step = STEP_RUN,
        )
        return reopened
    }

    /** Pins the candidate commit; null when this attempt's lease was taken over. */
    suspend fun pin(
        run: SelfDevelopmentRunEntity,
        sha: String,
        now: Long = System.currentTimeMillis(),
    ): SelfDevelopmentRunEntity? {
        val owner = run.leaseOwner ?: return null
        val pinned = SelfDevelopmentRunPolicy.withCandidate(run, sha, now)
        if (store.pinRunIfOwned(run.id, owner, pinned.candidateSha.orEmpty(), now) != 1) return null
        record(
            kind = ActivityKind.RESULT,
            objectiveId = run.objectiveId,
            message = "Pinned candidate commit ${sha.trim().take(12)}; tests and build must target it.",
            detail = sha.trim(),
            step = STEP_CANDIDATE,
        )
        return pinned
    }

    suspend fun recordTests(
        run: SelfDevelopmentRunEntity,
        detail: String,
        now: Long = System.currentTimeMillis(),
    ): SelfDevelopmentRunEntity? {
        val owner = run.leaseOwner ?: return null
        val updated = SelfDevelopmentRunPolicy.withTests(run, detail, now)
        if (store.recordTestsIfOwned(run.id, owner, updated.testResult, now) != 1) return null
        record(
            kind = ActivityKind.RESULT,
            objectiveId = run.objectiveId,
            message = "Tests recorded for the pinned commit.",
            detail = detail,
            step = STEP_TESTS,
        )
        return updated
    }

    suspend fun recordBuild(
        run: SelfDevelopmentRunEntity,
        detail: String,
        now: Long = System.currentTimeMillis(),
    ): SelfDevelopmentRunEntity? {
        val owner = run.leaseOwner ?: return null
        val updated = SelfDevelopmentRunPolicy.withBuild(run, detail, now)
        if (store.recordBuildIfOwned(run.id, owner, updated.buildResult, now) != 1) return null
        record(
            kind = ActivityKind.RESULT,
            objectiveId = run.objectiveId,
            message = "Build recorded for the pinned commit.",
            detail = detail,
            step = STEP_BUILD,
        )
        return updated
    }

    /**
     * Persists a terminal run and releases its lease. False means the run was taken over, so this
     * attempt must not report the outcome as its own. A verified run is logged by the mission
     * objective, not twice here.
     */
    suspend fun finish(run: SelfDevelopmentRunEntity): Boolean {
        val owner = run.leaseOwner ?: return false
        val rows = store.finishRunIfOwned(
            id = run.id,
            owner = owner,
            status = run.status,
            reason = run.lastError,
            gapKind = run.gapKind,
            failureKind = run.failureKind,
            now = run.finishedAt ?: run.updatedAt,
        )
        if (rows != 1) return false
        if (run.status == SelfDevelopmentRunStatus.BLOCKED.name) {
            record(
                kind = ActivityKind.FAILURE,
                objectiveId = run.objectiveId,
                message = "Verification stopped without a verified result.",
                detail = run.lastError,
                step = STEP_RUN,
            )
        }
        return true
    }

    suspend fun recordDecision(
        objectiveId: Long?,
        message: String,
        detail: String = "",
        step: String? = null,
    ) {
        record(ActivityKind.DECISION, objectiveId, message, detail, step)
    }

    /**
     * Stores the evidence of the read-only inspection that just finished for this objective's run,
     * so a retry can tell whether its observation still describes the same workspace.
     *
     * It records evidence only. The run's status is untouched, so a stored inspection can never
     * make a blocked run look verified; a retry still has to produce its own real results.
     *
     * A null [candidateCommit] is still evidence: the four files were read at the base head by a
     * run that stopped before pinning, and its retry resolves the branch live.
     */
    suspend fun recordInspection(
        objectiveId: Long,
        baseCommit: String,
        candidateCommit: String?,
        now: Long = System.currentTimeMillis(),
    ) {
        store.recordInspection(objectiveId, baseCommit, candidateCommit, now)
    }

    /**
     * Records one implementation proposal unless this objective already has the identical one.
     *
     * A blocked self-development objective is approved again after a retry, and the same
     * observation then produces the same plan. Appending a second copy of it would grow the
     * durable log on every retry without adding information, and the screen would show the same
     * plan twice. The comparison is the exact detail that would be stored (truncated the same
     * way), not a parsed key.
     *
     * @return true when a new proposal was appended, false when the identical one was already
     * recorded.
     */
    suspend fun recordProposalOnce(
        objectiveId: Long,
        proposal: DevelopmentProposalPolicy.Proposal,
    ): Boolean {
        val detail = DevelopmentProposalPolicy.render(proposal)
            .take(SelfDevelopmentRunPolicy.MAX_DETAIL_CHARS)
        if (store.recordedStageEntry(objectiveId, STEP_PROPOSAL, detail) != null) return false
        recordDecision(
            objectiveId = objectiveId,
            message = "Implementation proposal recorded for " +
                "'${proposal.title.take(120)}'; nothing was changed.",
            detail = detail,
            step = STEP_PROPOSAL,
        )
        return true
    }

    suspend fun record(
        kind: ActivityKind,
        objectiveId: Long?,
        message: String,
        detail: String = "",
        step: String? = null,
    ) {
        store.appendActivity(activity(kind, message, objectiveId = objectiveId, step = step, detail = detail))
    }

    fun observeActivity(limit: Int = 12): Flow<List<AutonomousActivityEntity>> = store.observeRecentActivity(limit)

    /**
     * The newest implementation proposals, newest first. They are read by step rather than by
     * matching the rendered text, so a screen can show a proposal without depending on its
     * wording.
     */
    fun observeProposals(limit: Int = 12): Flow<List<AutonomousActivityEntity>> =
        store.observeRecentActivityForStage(STEP_PROPOSAL, limit)

    companion object {
        /** Step of a recorded implementation proposal; it is a plan, not an applied change. */
        const val STEP_PROPOSAL = "PROPOSAL"
        const val STEP_RUN = "RUN"
        const val STEP_CANDIDATE = "CANDIDATE"
        const val STEP_TESTS = "TESTS"
        const val STEP_BUILD = "BUILD"
        const val STEP_EVALUATION = "EVALUATION"
    }
}

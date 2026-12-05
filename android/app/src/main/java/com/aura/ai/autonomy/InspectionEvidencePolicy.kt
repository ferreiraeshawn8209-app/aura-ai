package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity

/**
 * Decides whether a retry may reuse the read-only inspection a blocked run already recorded.
 *
 * The inspection reads the whole workspace: repository metadata, the candidate branch resolution
 * and four text files on the default branch. Repeating it for an unchanged state costs five
 * remote reads and can add nothing, but reusing it carelessly would silently drop a real
 * observation — a marker added since the last pass, or a branch that was finally created.
 *
 * So the decision never rests on "the same objective" or "the same commit". It is made from what
 * the previous pass actually recorded:
 *
 * - the pass must have completed and stored its evidence — a failed, partial or interrupted
 *   inspection records nothing and is always repeated;
 * - the run must be pinned to a commit, and that commit must be the one the inspection was made
 *   for, so an unchanged commit is compared instead of assumed;
 * - the default branch head the inspection read must still be the current one, because the files
 *   it read live there and a new commit there can add a marker the old pass could not see;
 * - the evidence must be younger than [MAX_AGE_MS], so a branch force-pushed away and back, or a
 *   long pause, cannot make an old observation stand in for the current refs.
 *
 * A reused inspection never completes or verifies the run: it only replaces the read, so the
 * run's status stays BLOCKED until a fresh attempt produces its own results.
 */
object InspectionEvidencePolicy {
    /**
     * How long a recorded inspection may be reused. This is a bound on staleness, not a cache
     * lifetime: past it the inspection runs again even when both commits still match.
     */
    const val MAX_AGE_MS = 24 * 60 * 60 * 1000L

    /** What one completed inspection recorded about the refs it observed. */
    data class Evidence(
        /** The default branch head whose files were read. */
        val baseCommit: String,
        /** The candidate commit the pass was made for. */
        val candidateCommit: String,
        /** When that pass finished. */
        val recordedAt: Long,
    )

    sealed interface Decision {
        /**
         * The recorded evidence may be reused if the base branch is still at
         * [Evidence.baseCommit]; the caller must read that head and confirm with [matchesBase].
         */
        data class CheckBase(val evidence: Evidence, val reason: String) : Decision

        /** The inspection must run, for [reason]. */
        data class Inspect(val reason: String) : Decision
    }

    /** The completed inspection a run recorded, or null when it recorded none. */
    fun evidenceOf(run: SelfDevelopmentRunEntity?): Evidence? {
        val recorded = run?.inspectionRecordedAt ?: return null
        val base = run.inspectionBaseCommit?.trim().orEmpty()
        val candidate = run.inspectionCommit?.trim().orEmpty()
        if (base.isEmpty() || candidate.isEmpty()) return null
        return Evidence(base, candidate, recorded)
    }

    fun decide(
        run: SelfDevelopmentRunEntity?,
        now: Long = System.currentTimeMillis(),
    ): Decision {
        if (run == null) {
            return Decision.Inspect(
                "no durable run record exists, so no inspection evidence was recorded",
            )
        }
        val pinned = run.candidateSha?.trim().orEmpty()
        if (pinned.isEmpty()) {
            return Decision.Inspect(
                "the run has no pinned candidate commit, so no inspection was made for a commit",
            )
        }
        val evidence = evidenceOf(run) ?: return Decision.Inspect(
            "the run recorded no completed inspection, so nothing observed can be reused",
        )
        if (evidence.candidateCommit != pinned) {
            return Decision.Inspect(
                "the pinned candidate commit changed to ${pinned.take(12)} since the inspection " +
                    "was recorded for ${evidence.candidateCommit.take(12)}",
            )
        }
        val age = now - evidence.recordedAt
        if (age < 0) {
            return Decision.Inspect(
                "the inspection was recorded in the future, so its age cannot be trusted",
            )
        }
        if (age > MAX_AGE_MS) {
            return Decision.Inspect(
                "the recorded inspection is ${age / 60_000L} minute(s) old, past the " +
                    "${MAX_AGE_MS / 3_600_000L}-hour bound; stale evidence is not reused",
            )
        }
        return Decision.CheckBase(
            evidence,
            "the run is still pinned to ${pinned.take(12)} and its inspection was recorded " +
                "${age / 60_000L} minute(s) ago",
        )
    }

    /** True only when the live base head is exactly the one the inspection read. */
    fun matchesBase(evidence: Evidence, currentBaseCommit: String?): Boolean {
        val current = currentBaseCommit?.trim().orEmpty()
        return current.isNotEmpty() && current == evidence.baseCommit
    }
}

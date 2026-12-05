package com.aura.ai.autonomy

/**
 * Guards the only place where autonomous self-development may touch code: an isolated
 * review branch name, an explicit owner approval, and build plus test evidence that was
 * produced for the candidate commit itself (never for the default branch).
 *
 * The plan only *names* the review branch. This policy and [SelfDevelopmentWorkspace]
 * cannot create branches, commits or checkpoints: `ICodingRepository` exposes read, build
 * and test operations here, and the existing write path only creates a branch together
 * with a proposed change. Nothing is therefore claimed as existing until the owner's
 * pull-request flow actually creates it.
 *
 * The review branch embeds the objective id, so it is unique per objective and can never be a
 * comparison baseline: [Plan.capability] is the stable key a verified run is compared on, so a
 * later objective developing the same capability is measured against an earlier one.
 *
 * [SelfDevelopmentRunner] is the only caller that records outcomes; these are the naming and
 * evidence-text rules it applies, and [evidence] is only used once the durable run record
 * holds both a real test result and a real build result for the pinned commit.
 */
object SelfDevelopmentPolicy {
    const val BRANCH_PREFIX = "aura/self-dev"

    data class Plan(
        val objectiveId: Long,
        val title: String,
        /** Reserved name for review work; nothing is created under it here. */
        val branch: String,
        /** Stable capability key, shared by every objective with the same title. */
        val capability: String,
        /** Read-only base. It is never modified, so it stays the restore point. */
        val baseBranch: String,
    )

    fun plan(objectiveId: Long, title: String, baseBranch: String = "main"): Plan {
        val base = baseBranch.trim().ifBlank { "main" }
        val slug = title.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(32)
            .ifBlank { "objective" }
        val branch = "$BRANCH_PREFIX-$objectiveId-$slug"
        return Plan(
            objectiveId = objectiveId,
            title = title,
            branch = branch,
            capability = slug,
            baseBranch = base,
        )
    }

    fun isIsolated(plan: Plan, defaultBranch: String): Boolean =
        plan.branch.startsWith("$BRANCH_PREFIX-") &&
            !plan.branch.equals(defaultBranch.trim(), ignoreCase = true) &&
            plan.baseBranch.isNotBlank()

    /**
     * Evidence text for a resolved run, composed from the durable per-stage results so it
     * stays truthful when part of the run happened before a restart.
     */
    fun evidence(
        plan: Plan,
        candidateCommit: String?,
        buildDetail: String,
        testDetail: String,
    ): String {
        val commitLabel = candidateCommit?.take(12)?.ifBlank { null } ?: "unrecorded commit"
        return buildString {
            append("Verified candidate branch '${plan.branch}' on top of '${plan.baseBranch}' at $commitLabel. ")
            append("Aura verifies the candidate commit only; a successful run for the default branch or another commit is ")
            append("never accepted as evidence for this change. ")
            append("'${plan.baseBranch}' was left untouched, so it is the restore point. ")
            append("Build: ${buildDetail.ifBlank { "no build evidence" }}. ")
            append("Tests: ${testDetail.ifBlank { "no test evidence" }}. ")
            append("Nothing was merged or deployed; the owner still reviews any proposed change.")
        }
    }
}

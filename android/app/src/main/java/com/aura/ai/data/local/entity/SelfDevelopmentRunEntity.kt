package com.aura.ai.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Durable checkpoint of one owner-approved verification of a self-development objective.
 *
 * It stores only what a restart cannot recompute cheaply and must not recompute
 * differently: the exact candidate commit, and the real build and test results, each
 * written as soon as it exists. A resumed run re-enters the same ordered steps and skips
 * whatever is already recorded here, so progress is recovered from the data itself rather
 * than from a lease or a stage state machine.
 *
 * [starts] bounds the loop: a run that is killed before making progress is resumed, but a
 * run that keeps dying without recording anything is blocked instead of restarting forever.
 */
@Entity(
    tableName = "self_development_runs",
    indices = [Index(value = ["objectiveId"], unique = true)],
)
data class SelfDevelopmentRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val objectiveId: Long,
    val branch: String,
    /**
     * Stable capability key, shared by objectives that develop the same capability. The review
     * branch embeds the objective id, so it can never be a comparison baseline; the previous
     * verified run is selected by this key instead.
     */
    @ColumnInfo(defaultValue = "")
    val capability: String = "",
    val status: String = SelfDevelopmentRunStatus.RUNNING.name,
    /** The commit the tests and build must run against; null until the branch is pinned. */
    val candidateSha: String? = null,
    val testResult: String = "",
    val buildResult: String = "",
    /**
     * The owner asked for this commit to be verified by a new CI run rather than the failed or
     * cancelled run reuse would accept. Stored, not just passed, so a resumed attempt keeps the
     * owner's instruction instead of silently falling back to reuse.
     */
    val freshVerification: Boolean = false,
    /**
     * The attempt that currently owns this run, or null when nobody is working on it. The lease is
     * taken by one atomic UPDATE, so two execution paths cannot both work on the same objective.
     */
    val leaseOwner: String? = null,
    /**
     * When the lease expires. A killed process never releases its lease, so an expired lease is
     * how another attempt recovers the run instead of the record staying busy forever.
     */
    val leaseUntil: Long? = null,
    /** Set only when the run stopped on an observation about the code, never on infra trouble. */
    val gapKind: String? = null,
    /** Classified reason for the stop, so a tooling failure is never read as a code defect. */
    val failureKind: String? = null,
    val lastError: String = "",
    val starts: Int = 0,
    val startedAt: Long,
    val updatedAt: Long,
    val finishedAt: Long? = null,
    /**
     * The default branch head the read-only inspection read its files at, or null when no
     * completed inspection was recorded. An inspection sees the whole workspace, not just the
     * pinned review commit, so this is what makes its evidence about a state instead of about
     * "the same objective".
     */
    val inspectionBaseCommit: String? = null,
    /**
     * The candidate commit the recorded inspection was completed for, or null. A retry compares
     * it with the run's pinned commit: the same commit alone is never enough, the pass must also
     * have completed and its evidence must still be young enough to describe the same refs.
     */
    val inspectionCommit: String? = null,
    /** When that inspection finished; the age bound on reusing it. Null means none was recorded. */
    val inspectionRecordedAt: Long? = null,
)

enum class SelfDevelopmentRunStatus { RUNNING, VERIFIED, BLOCKED }

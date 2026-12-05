package com.aura.ai.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Durable claim on "one dispatch per workflow, branch and commit".
 *
 * The in-process mutex cannot help when two execution paths live in different processes, so the
 * right to dispatch is decided by this row: one statement inserts it, and a second attempt either
 * finds a live claim (and observes the run the first one dispatched) or takes over a claim whose
 * holder died, because it expired.
 *
 * [expiresAt] is what makes the claim recoverable rather than a permanent lock; [holder] scopes
 * the release so only the attempt that took the claim can give it back.
 */
@Entity(
    tableName = "workflow_dispatch_claims",
    indices = [Index(value = ["expiresAt"])],
)
data class WorkflowDispatchClaimEntity(
    @PrimaryKey val claimKey: String,
    val holder: String,
    val claimedAt: Long,
    val expiresAt: Long,
)

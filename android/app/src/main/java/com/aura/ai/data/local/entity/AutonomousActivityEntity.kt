package com.aura.ai.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Append-only record of what Aura decided and what actually happened. It survives restarts,
 * so a resumed mission can report real previous outcomes instead of only intentions.
 */
@Entity(
    tableName = "autonomous_activity_log",
    indices = [Index("createdAt"), Index("objectiveId"), Index("kind")],
)
data class AutonomousActivityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val objectiveId: Long? = null,
    val stage: String? = null,
    val message: String,
    val detail: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

enum class ActivityKind { DECISION, ACTION, RESULT, FAILURE, RECOVERY }

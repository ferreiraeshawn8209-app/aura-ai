package com.aura.ai.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A recoverable, individually auditable objective generated under Aura's master mission. */
@Entity(
    tableName = "autonomous_objectives",
    indices = [Index("status"), Index("parentObjectiveId"), Index(value = ["sourceKey"], unique = true)],
)
data class AutonomousObjectiveEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val parentObjectiveId: Long? = null,
    val title: String,
    val category: String,
    val priority: String,
    val status: String = ObjectiveStatus.QUEUED.name,
    val requiresOwnerApproval: Boolean = false,
    val researchGoalId: Long? = null,
    val sourceKey: String,
    val evidence: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
)

enum class ObjectiveStatus { QUEUED, ACTIVE, AWAITING_APPROVAL, COMPLETED, BLOCKED }

enum class ObjectivePriority { LOW, NORMAL, HIGH, CRITICAL }

/**
 * Label vocabulary for objectives. Persisted as a String, so adding values needs no Room migration.
 * [LONGEVITY] is mission rank 2 and [CONTINUITY] is the cross-cutting requirement from the
 * master directive (issue #21); neither is interchangeable with generic [RESEARCH].
 */
enum class ObjectiveCategory { INCOME, LONGEVITY, CONTINUITY, RESEARCH, LEARNING, SELF_DEVELOPMENT, EVALUATION }

package com.aura.ai.data.local.entity

import androidx.room.ColumnInfo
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
    /**
     * True when an observed development gap created this objective; false for every other one.
     *
     * The gap-derived classification used to be read from the `sourceKey` prefix ("gap:") by
     * DevelopmentProposalPolicy, which silently coupled that policy to the key format another
     * component writes. It is now a column: existing rows are backfilled once by the 10 → 11
     * migration, and afterwards nothing parses the key. Planned, owner-authored and follow-up
     * objectives — and a row written before this column existed — are all `false`.
     */
    @ColumnInfo(defaultValue = "0")
    val gapDerived: Boolean = false,
)

enum class ObjectiveStatus { QUEUED, ACTIVE, AWAITING_APPROVAL, COMPLETED, BLOCKED }

enum class ObjectivePriority { LOW, NORMAL, HIGH, CRITICAL }


/**
 * Label vocabulary for objectives. Persisted as a String, so adding values needs no Room migration.
 * [LONGEVITY] is mission rank 2 and [CONTINUITY] is the cross-cutting requirement from the
 * master directive (issue #21); neither is interchangeable with generic [RESEARCH].
 */
enum class ObjectiveCategory { INCOME, LONGEVITY, CONTINUITY, RESEARCH, LEARNING, SELF_DEVELOPMENT, EVALUATION }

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
     * Where this objective came from, stored so no other component has to infer it.
     *
     * The gap provenance used to be read from the `sourceKey` prefix ("gap:") by
     * DevelopmentProposalPolicy, which silently coupled that policy to the key format another
     * component writes. It is now a column: existing rows are backfilled once by the 10 → 11
     * migration, and afterwards nothing parses the key.
     */
    @ColumnInfo(defaultValue = "'PLANNED'")
    val origin: String = ObjectiveOrigin.PLANNED.name,
)

enum class ObjectiveStatus { QUEUED, ACTIVE, AWAITING_APPROVAL, COMPLETED, BLOCKED }

enum class ObjectivePriority { LOW, NORMAL, HIGH, CRITICAL }

/**
 * How an objective came to exist. Persisted as a String in [AutonomousObjectiveEntity.origin], so
 * the column can be added to an installed database without rewriting any row's meaning.
 *
 * [GAP] means an observed development gap created it; [PLANNED] is every planned, owner-authored
 * or follow-up objective, and is also the value a row written before this column existed keeps.
 */
enum class ObjectiveOrigin {
    PLANNED,
    GAP;

    companion object {
        /** Parses a stored value; a null or unknown one is [PLANNED], the pre-column default. */
        fun from(stored: String?): ObjectiveOrigin =
            entries.firstOrNull { it.name == stored?.trim() } ?: PLANNED
    }
}

/**
 * Label vocabulary for objectives. Persisted as a String, so adding values needs no Room migration.
 * [LONGEVITY] is mission rank 2 and [CONTINUITY] is the cross-cutting requirement from the
 * master directive (issue #21); neither is interchangeable with generic [RESEARCH].
 */
enum class ObjectiveCategory { INCOME, LONGEVITY, CONTINUITY, RESEARCH, LEARNING, SELF_DEVELOPMENT, EVALUATION }

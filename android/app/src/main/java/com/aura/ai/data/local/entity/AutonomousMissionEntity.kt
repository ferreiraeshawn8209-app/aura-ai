package com.aura.ai.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The one persistent, owner-controlled mission for Aura's autonomous work.
 * Objectives stay in their own table so changing the mission never erases the
 * queue, completed evidence, research, memories, or existing task history.
 */
@Entity(tableName = "autonomous_mission_state")
data class AutonomousMissionEntity(
    @PrimaryKey val id: String = MASTER_MISSION_ID,
    val mission: String,
    val pursueEnabled: Boolean = false,
    val activeObjectiveId: Long? = null,
    val currentActivity: String = "Standing by for the owner to enable Pursue Goal.",
    val nextObjective: String = "Preparing the first safe objective.",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    companion object {
        const val MASTER_MISSION_ID = "aura-master-mission"
    }
}

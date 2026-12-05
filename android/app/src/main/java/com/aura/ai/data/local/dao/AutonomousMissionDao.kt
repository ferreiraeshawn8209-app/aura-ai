package com.aura.ai.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.aura.ai.data.local.entity.AutonomousMissionEntity
import com.aura.ai.data.local.entity.AutonomousObjectiveEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AutonomousMissionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveMission(mission: AutonomousMissionEntity)

    @Query("SELECT * FROM autonomous_mission_state WHERE id = :id LIMIT 1")
    suspend fun mission(id: String = AutonomousMissionEntity.MASTER_MISSION_ID): AutonomousMissionEntity?

    @Query("SELECT * FROM autonomous_mission_state WHERE id = :id LIMIT 1")
    fun observeMission(id: String = AutonomousMissionEntity.MASTER_MISSION_ID): Flow<AutonomousMissionEntity?>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertObjective(objective: AutonomousObjectiveEntity): Long

    @Query("SELECT * FROM autonomous_objectives ORDER BY createdAt DESC, id DESC")
    fun observeObjectives(): Flow<List<AutonomousObjectiveEntity>>

    @Query("SELECT * FROM autonomous_objectives WHERE id = :id LIMIT 1")
    suspend fun objective(id: Long): AutonomousObjectiveEntity?

    @Query("SELECT * FROM autonomous_objectives ORDER BY createdAt ASC, id ASC")
    suspend fun allObjectives(): List<AutonomousObjectiveEntity>

    @Query("SELECT * FROM autonomous_objectives WHERE status = 'ACTIVE' ORDER BY updatedAt DESC LIMIT 1")
    suspend fun activeObjective(): AutonomousObjectiveEntity?

    // All safe queued work is returned. Ranking lives in ObjectiveSelectionPolicy and is unit tested.
    @Query("""
        SELECT * FROM autonomous_objectives
        WHERE status = 'QUEUED' AND requiresOwnerApproval = 0
        ORDER BY createdAt ASC, id ASC
    """)
    suspend fun eligibleObjectives(): List<AutonomousObjectiveEntity>

    @Query("UPDATE autonomous_objectives SET status = :status, evidence = :evidence, updatedAt = :updatedAt, completedAt = :completedAt WHERE id = :id")
    suspend fun updateObjectiveStatus(
        id: Long,
        status: String,
        evidence: String,
        updatedAt: Long,
        completedAt: Long? = null,
    )
}

package com.aura.ai.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.aura.ai.data.local.entity.ResearchGoalEntity
import com.aura.ai.data.local.entity.ResearchReportEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ResearchDao {
    @Insert
    suspend fun insertGoal(goal: ResearchGoalEntity): Long

    @Update
    suspend fun updateGoal(goal: ResearchGoalEntity)

    @Query("UPDATE research_goals SET lastRunAt = :lastRunAt WHERE id = :id")
    suspend fun updateGoalLastRunAt(id: Long, lastRunAt: Long)

    @Query("DELETE FROM research_goals WHERE id = :id")
    suspend fun deleteGoal(id: Long)

    @Query("SELECT * FROM research_goals ORDER BY createdAt DESC")
    fun observeGoals(): Flow<List<ResearchGoalEntity>>

    @Query("SELECT * FROM research_goals WHERE id = :id LIMIT 1")
    suspend fun getGoal(id: Long): ResearchGoalEntity?

    @Query("SELECT COUNT(*) FROM research_goals WHERE enabled = 1")
    suspend fun enabledGoalCount(): Int

    @Query("SELECT COUNT(*) FROM research_goals")
    suspend fun goalCount(): Int

    @Query("SELECT * FROM research_goals WHERE enabled = 1 AND (lastRunAt IS NULL OR lastRunAt <= :dueBefore) ORDER BY COALESCE(lastRunAt, 0) ASC LIMIT :limit")
    suspend fun dueGoals(dueBefore: Long, limit: Int): List<ResearchGoalEntity>

    @Insert
    suspend fun insertReport(report: ResearchReportEntity): Long

    @Query("SELECT * FROM research_reports WHERE goalId = :goalId ORDER BY createdAt DESC, id DESC LIMIT 1")
    suspend fun latestReportForGoal(goalId: Long): ResearchReportEntity?

    @Query("SELECT * FROM research_reports WHERE goalId = :goalId AND status = 'COMPLETE' ORDER BY COALESCE(completedAt, createdAt) DESC, id DESC LIMIT 1")
    suspend fun latestCompletedReportForGoal(goalId: Long): ResearchReportEntity?

    @Update
    suspend fun updateReport(report: ResearchReportEntity)

    @Query("UPDATE research_reports SET reviewedAt = :reviewedAt WHERE id = :id AND status = 'COMPLETE'")
    suspend fun approveReport(id: Long, reviewedAt: Long = System.currentTimeMillis())

    @Query("SELECT * FROM research_reports WHERE reviewedAt IS NOT NULL AND status = 'COMPLETE' ORDER BY COALESCE(completedAt, createdAt) DESC LIMIT :limit")
    suspend fun recentApprovedReports(limit: Int): List<ResearchReportEntity>

    @Query("SELECT * FROM research_reports ORDER BY createdAt DESC LIMIT :limit")
    fun observeReports(limit: Int = 50): Flow<List<ResearchReportEntity>>

    @Query("DELETE FROM research_reports WHERE createdAt < :olderThan")
    suspend fun deleteReportsOlderThan(olderThan: Long)
}

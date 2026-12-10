package com.aura.ai.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.aura.ai.data.local.entity.TaskHistoryEntity
import com.aura.ai.data.local.entity.TaskOutcome
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskHistoryDao {

    @Insert
    suspend fun insert(entry: TaskHistoryEntity): Long

    /**
     * Retention cleanup. A run that is still `RUNNING` has no finish time yet, so it is never
     * deleted here: it is either resumed or discarded on purpose.
     */
    @Query("DELETE FROM task_history WHERE status != 'RUNNING' AND finishedAt < :cutoff")
    suspend fun deleteFinishedBefore(cutoff: Long)

    @Query("DELETE FROM task_history")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM task_history")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM task_history ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<TaskHistoryEntity>>

    @Query("SELECT * FROM task_history WHERE request LIKE '%' || :query || '%' ORDER BY startedAt DESC LIMIT :limit")
    suspend fun similar(query: String, limit: Int = 5): List<TaskHistoryEntity>

    @Query("SELECT * FROM task_history WHERE status = :status ORDER BY updatedAt DESC, id DESC LIMIT 1")
    suspend fun latestWithStatus(status: String): TaskHistoryEntity?

    @Query("SELECT * FROM task_history WHERE id = :id")
    suspend fun byId(id: Long): TaskHistoryEntity?

    /** Save the plan of a new attempt without touching completed-step progress. */
    @Query("UPDATE task_history SET planJson = :planJson, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updatePlan(id: Long, planJson: String, updatedAt: Long)

    /** Saved after every step, so a resume knows exactly what already happened. */
    @Query(
        "UPDATE task_history SET currentStepIndex = :currentStepIndex, " +
            "completedStepsJson = :completedStepsJson, updatedAt = :updatedAt WHERE id = :id",
    )
    suspend fun updateProgress(
        id: Long,
        currentStepIndex: Int,
        completedStepsJson: String,
        updatedAt: Long,
    )

    /**
     * One statement writes the finished step and its result together, so a kill can never leave a
     * step marked done without the observation that justifies it.
     */
    @Query(
        "UPDATE task_history SET currentStepIndex = :currentStepIndex, " +
            "completedStepsJson = :completedStepsJson, outcomeJson = :observationsJson, " +
            "updatedAt = :updatedAt WHERE id = :id",
    )
    suspend fun saveStepProgress(
        id: Long,
        currentStepIndex: Int,
        completedStepsJson: String,
        observationsJson: String,
        updatedAt: Long,
    )

    @Query(
        "UPDATE task_history SET status = :status, outcomeJson = :outcomeJson, outcome = :outcome, " +
            "currentStepIndex = :currentStepIndex, completedStepsJson = :completedStepsJson, " +
            "updatedAt = :updatedAt, finishedAt = :finishedAt WHERE id = :id",
    )
    suspend fun finish(
        id: Long,
        status: String,
        outcomeJson: String,
        outcome: TaskOutcome,
        currentStepIndex: Int,
        completedStepsJson: String,
        updatedAt: Long,
        finishedAt: Long,
    )

    @Query("UPDATE task_history SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, updatedAt: Long)

    /** Only one task can be resumable: starting a new one retires any older unfinished row. */
    @Query(
        "UPDATE task_history SET status = 'CANCELLED', finishedAt = :now, updatedAt = :now " +
            "WHERE status = 'RUNNING' AND id != :keepId",
    )
    suspend fun cancelOtherRunning(keepId: Long, now: Long)
}

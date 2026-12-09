package com.aura.ai.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.aura.ai.data.local.entity.MemoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {
    @Insert
    suspend fun insertMemory(memory: MemoryEntity): Long

    @Update
    suspend fun updateMemory(memory: MemoryEntity)

    @Delete
    suspend fun deleteMemory(memory: MemoryEntity)

    @Query("DELETE FROM memory WHERE type = :type")
    suspend fun deleteMemoriesByType(type: String)

    @Query("SELECT * FROM memory WHERE id = :id")
    suspend fun getMemoryById(id: Long): MemoryEntity?

    @Query("SELECT * FROM memory WHERE type = :type ORDER BY importance DESC, updatedTimestamp DESC")
    fun getMemoriesByType(type: String): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memory ORDER BY importance DESC, updatedTimestamp DESC LIMIT :limit")
    fun getTopMemories(limit: Int = 20): Flow<List<MemoryEntity>>

    @Query(
        "SELECT * FROM memory WHERE status = 'ACTIVE' AND content LIKE '%' || :query || '%' " +
            "ORDER BY importance DESC, updatedTimestamp DESC",
    )
    fun searchMemories(query: String): Flow<List<MemoryEntity>>

    /** Bounded candidate set for relevance ranking; [MemoryRetrieval] does the scoring. */
    @Query("SELECT * FROM memory WHERE status = 'ACTIVE' ORDER BY importance DESC, updatedTimestamp DESC LIMIT :limit")
    suspend fun getActiveMemories(limit: Int): List<MemoryEntity>

    /** Retires a replaced memory without deleting it; the audit trail keeps both rows. */
    @Query(
        "UPDATE memory SET status = 'SUPERSEDED', supersededBy = :newId, updatedTimestamp = :now WHERE id = :oldId",
    )
    suspend fun supersede(oldId: Long, newId: Long, now: Long): Int

    @Query("UPDATE memory SET status = :status, updatedTimestamp = :now WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, now: Long): Int

    /** Records that a recalled memory was actually used, so useful memories rank higher. */
    @Query("UPDATE memory SET useCount = useCount + 1, lastUsedAt = :now WHERE id IN (:ids)")
    suspend fun markUsed(ids: List<Long>, now: Long): Int

    @Query("DELETE FROM memory WHERE createdTimestamp < :beforeTimestamp")
    suspend fun deleteMemoriesOlderThan(beforeTimestamp: Long)

    @Query("SELECT COUNT(*) FROM memory")
    suspend fun getMemoryCount(): Int
}

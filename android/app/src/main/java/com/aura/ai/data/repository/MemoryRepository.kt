package com.aura.ai.data.repository

import com.aura.ai.data.local.dao.MemoryDao
import com.aura.ai.data.local.entity.MemoryCategory
import com.aura.ai.data.local.entity.MemoryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject

class MemoryRepository @Inject constructor(
    private val memoryDao: MemoryDao
) {
    suspend fun recall(query: String): List<MemoryEntity> {
        return memoryDao.searchMemories(query).firstOrNull() ?: emptyList()
    }

    suspend fun remember(
        content: String,
        category: MemoryCategory = MemoryCategory.FACT,
        importance: Float = 0.5f,
        source: String = "user"
    ): Long {
        return rememberFact(
            type = category.name,
            content = content,
            importance = (importance * 10).toInt(),
            source = source,
        )
    }

    fun observeAll(): Flow<List<MemoryEntity>> {
        return memoryDao.getTopMemories(100)
    }

    suspend fun rememberFact(
        type: String,
        content: String,
        importance: Int = 5,
        source: String = "user",
    ): Long {
        return memoryDao.insertMemory(
            MemoryEntity(
                type = type,
                content = content,
                importance = importance.coerceIn(1, 10),
                metadata = buildJsonObject {
                    put("source", source.trim().ifBlank { "unknown" })
                    put("category", type)
                }.toString(),
            )
        )
    }

    suspend fun updateMemory(id: Long, content: String, importance: Int? = null) {
        val memory = memoryDao.getMemoryById(id) ?: return
        memoryDao.updateMemory(
            memory.copy(
                content = content,
                importance = importance?.coerceIn(1, 10) ?: memory.importance,
                updatedTimestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun forget(id: Long) {
        val memory = memoryDao.getMemoryById(id) ?: return
        memoryDao.deleteMemory(memory)
    }

    suspend fun forgetByType(type: String) {
        memoryDao.deleteMemoriesByType(type)
    }

    fun searchMemories(query: String): Flow<List<MemoryEntity>> {
        return memoryDao.searchMemories(query)
    }

    fun getMemoriesByType(type: String): Flow<List<MemoryEntity>> {
        return memoryDao.getMemoriesByType(type)
    }

    fun getRelevantMemories(limit: Int = 20): Flow<List<MemoryEntity>> {
        return memoryDao.getTopMemories(limit)
    }

    suspend fun getMemoryCount(): Int {
        return memoryDao.getMemoryCount()
    }
}

package com.aura.ai.data.repository

import com.aura.ai.data.local.dao.MemoryDao
import com.aura.ai.data.local.entity.MemoryCategory
import com.aura.ai.data.local.entity.MemoryEntity
import com.aura.ai.data.local.entity.MemoryProvenance
import com.aura.ai.data.local.entity.MemoryStatus
import com.aura.ai.memory.MemoryMaintenance
import com.aura.ai.memory.MemoryQuality
import com.aura.ai.memory.MemoryRetrieval
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject

/**
 * The single memory store for the app. Memories are written with their provenance, recalled by
 * relevance instead of insertion order, corrected by retiring the old statement, and merged by
 * maintenance. Nothing is deleted by a correction or a merge: the replaced row keeps its content
 * and gains the id that replaced it.
 */
class MemoryRepository @Inject constructor(
    private val memoryDao: MemoryDao,
) {
    suspend fun recall(query: String): List<MemoryEntity> {
        return memoryDao.searchMemories(query).firstOrNull() ?: emptyList()
    }

    suspend fun remember(
        content: String,
        category: MemoryCategory = MemoryCategory.FACT,
        importance: Float = 0.5f,
        source: String = "user",
        provenance: MemoryProvenance = MemoryProvenance.USER_STATED,
        expiresAt: Long? = null,
    ): Long {
        return rememberFact(
            type = category.name,
            content = content,
            importance = (importance * 10).toInt(),
            source = source,
            provenance = provenance,
            expiresAt = expiresAt,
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
        provenance: MemoryProvenance = MemoryProvenance.USER_STATED,
        expiresAt: Long? = null,
    ): Long {
        return memoryDao.insertMemory(
            MemoryEntity(
                type = type,
                content = content,
                importance = importance.coerceIn(1, 10),
                provenance = provenance.name,
                confidence = provenance.baseConfidence,
                expiresAt = expiresAt,
                metadata = buildJsonObject {
                    put("source", source.trim().ifBlank { "unknown" })
                    put("category", type)
                }.toString(),
            )
        )
    }

    /**
     * Relevance-based recall for prompts. Only ACTIVE memories are considered, the candidates
     * are bounded, and every returned memory is marked as used so genuinely useful memories keep
     * ranking higher.
     */
    suspend fun recallRelevant(
        query: String,
        limit: Int = 8,
        now: Long = System.currentTimeMillis(),
    ): List<MemoryEntity> {
        val candidates = memoryDao.getActiveMemories(RECALL_CANDIDATES)
        val ranked = MemoryRetrieval.rank(candidates, query, limit, now)
        if (ranked.isNotEmpty()) {
            runCatching { memoryDao.markUsed(ranked.map { it.id }, now) }
        }
        return ranked
    }

    /**
     * Applies an explicit owner correction. The new statement is saved as confirmed and the
     * closest saved memory is retired, so later prompts recall the correction only.
     */
    suspend fun applyCorrection(
        corrected: String,
        category: MemoryCategory = MemoryCategory.PREFERENCE,
        now: Long = System.currentTimeMillis(),
    ): Correction {
        val candidates = memoryDao.getActiveMemories(CORRECTION_CANDIDATES)
        val previous = MemoryMaintenance.correctionTarget(corrected, candidates, now)
        val newId = rememberFact(
            type = category.name,
            content = corrected,
            importance = previous?.importance ?: 8,
            source = "owner-correction",
            provenance = MemoryProvenance.USER_CONFIRMED,
        )
        if (previous != null) {
            memoryDao.supersede(previous.id, newId, now)
        }
        return Correction(previous = previous, newId = newId)
    }

    /**
     * Merges duplicates and retires memories past their expiry. Safe to repeat: a memory that is
     * no longer active is skipped, and the number of changed rows is reported honestly.
     */
    suspend fun consolidate(now: Long = System.currentTimeMillis()): Consolidation {
        val candidates = memoryDao.getActiveMemories(CONSOLIDATION_CANDIDATES)
        var superseded = 0
        for (loser in MemoryMaintenance.duplicateLosers(candidates, now)) {
            val keeper = candidates.firstOrNull {
                it.id != loser.id &&
                    MemoryQuality.isActive(it) &&
                    MemoryMaintenance.isDuplicate(it, loser)
            } ?: continue
            if (memoryDao.supersede(loser.id, keeper.id, now) == 1) superseded++
        }
        var outdated = 0
        for (memory in candidates) {
            if (!MemoryQuality.isExpired(memory, now)) continue
            if (memoryDao.updateStatus(memory.id, MemoryStatus.OUTDATED.name, now) == 1) outdated++
        }
        return Consolidation(superseded = superseded, markedOutdated = outdated)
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

    /** What a correction replaced, and the id of the confirmed statement now in its place. */
    data class Correction(val previous: MemoryEntity?, val newId: Long)

    data class Consolidation(val superseded: Int, val markedOutdated: Int) {
        val changed: Boolean get() = superseded > 0 || markedOutdated > 0
    }

    private companion object {
        const val RECALL_CANDIDATES = 200
        const val CORRECTION_CANDIDATES = 200
        const val CONSOLIDATION_CANDIDATES = 500
    }
}

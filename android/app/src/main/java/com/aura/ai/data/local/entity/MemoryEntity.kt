package com.aura.ai.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "memory")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val type: String, // PREFERENCE, FACT, WORKFLOW, INSTRUCTION, PROJECT_CONTEXT, USER_SETTING, SKILL_REFERENCE
    val content: String,
    val importance: Int = 5, // 1-10 scale
    val createdTimestamp: Long = System.currentTimeMillis(),
    val updatedTimestamp: Long = System.currentTimeMillis(),
    val metadata: String = "{}", // JSON string for flexible metadata
    /** See [MemoryProvenance]: who or what produced this statement. */
    val provenance: String = MemoryProvenance.USER_STATED.name,
    /** 0-100; [MemoryQuality] applies age decay and expiry on top of this stored value. */
    val confidence: Int = MemoryProvenance.USER_STATED.baseConfidence,
    /** See [MemoryStatus]; only an ACTIVE memory can be recalled. */
    val status: String = MemoryStatus.ACTIVE.name,
    /** The memory that replaced this one, when it was corrected or merged. */
    val supersededBy: Long? = null,
    val lastUsedAt: Long? = null,
    val useCount: Int = 0,
    /** When the fact stops being reliable, or null for no expiry. */
    val expiresAt: Long? = null,
) {
    val category: MemoryCategory
        get() = runCatching { MemoryCategory.valueOf(type) }.getOrDefault(MemoryCategory.GENERAL)

    val accessCount: Int
        get() = 1
}

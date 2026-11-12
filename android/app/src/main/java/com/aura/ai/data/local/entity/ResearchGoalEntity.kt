package com.aura.ai.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "research_goals")
data class ResearchGoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val topic: String,
    val enabled: Boolean = true,
    val intervalHours: Int = 24,
    val createdAt: Long = System.currentTimeMillis(),
    val lastRunAt: Long? = null,
)

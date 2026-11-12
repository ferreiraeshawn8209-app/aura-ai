package com.aura.ai.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "research_reports",
    foreignKeys = [ForeignKey(
        entity = ResearchGoalEntity::class,
        parentColumns = ["id"],
        childColumns = ["goalId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("goalId"), Index("createdAt")],
)
data class ResearchReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val goalId: Long,
    val topic: String,
    val status: String,
    val summary: String = "",
    val findings: String = "",
    val sourcesJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val reviewedAt: Long? = null,
    val error: String? = null,
)

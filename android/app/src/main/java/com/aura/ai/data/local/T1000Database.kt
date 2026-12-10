package com.aura.ai.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.aura.ai.data.local.dao.AgentActionDao
import com.aura.ai.data.local.dao.AutonomousWorkDao
import com.aura.ai.data.local.dao.MemoryDao
import com.aura.ai.data.local.dao.MessageDao
import com.aura.ai.data.local.dao.ResearchDao
import com.aura.ai.data.local.dao.SkillDao
import com.aura.ai.data.local.dao.TaskHistoryDao
import com.aura.ai.data.local.entity.AgentActionEntity
import com.aura.ai.data.local.entity.AutonomousActivityEntity
import com.aura.ai.data.local.entity.AutonomousMissionEntity
import com.aura.ai.data.local.entity.AutonomousObjectiveEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity
import com.aura.ai.data.local.entity.MemoryEntity
import com.aura.ai.data.local.entity.MessageEntity
import com.aura.ai.data.local.entity.ResearchGoalEntity
import com.aura.ai.data.local.entity.ResearchReportEntity
import com.aura.ai.data.local.entity.SkillEntity
import com.aura.ai.data.local.entity.TaskHistoryEntity
import com.aura.ai.data.local.entity.WorkflowDispatchClaimEntity

/** The schema version every supported installation upgrades to through the migration chain. */
internal const val T1000_SCHEMA_VERSION = 14

@Database(
    entities = [
        MemoryEntity::class,
        SkillEntity::class,
        AgentActionEntity::class,
        TaskHistoryEntity::class,
        MessageEntity::class,
        ResearchGoalEntity::class,
        ResearchReportEntity::class,
        AutonomousMissionEntity::class,
        AutonomousObjectiveEntity::class,
        SelfDevelopmentRunEntity::class,
        AutonomousActivityEntity::class,
        WorkflowDispatchClaimEntity::class,
    ],
    version = T1000_SCHEMA_VERSION,
    exportSchema = false
)
abstract class T1000Database : RoomDatabase() {
    abstract fun memoryDao(): MemoryDao
    abstract fun skillDao(): SkillDao
    abstract fun agentActionDao(): AgentActionDao
    abstract fun taskHistoryDao(): TaskHistoryDao
    abstract fun messageDao(): MessageDao
    abstract fun researchDao(): ResearchDao
    abstract fun autonomousMissionDao(): com.aura.ai.data.local.dao.AutonomousMissionDao
    abstract fun autonomousWorkDao(): AutonomousWorkDao
}

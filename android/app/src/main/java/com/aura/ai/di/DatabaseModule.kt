package com.aura.ai.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aura.ai.data.local.MemoryProvenanceMigration12To13
import com.aura.ai.data.local.ObjectiveGapDerivedMigration10To11
import com.aura.ai.data.local.SelfDevelopmentRunMigration11To12
import com.aura.ai.data.local.SelfDevelopmentRunMigration9To10
import com.aura.ai.data.local.T1000Database
import com.aura.ai.data.local.TaskRecoveryMigration13To14
import com.aura.ai.data.local.WorkflowDispatchClaimMigration8To9
import com.aura.ai.data.local.dao.AutonomousMissionDao
import com.aura.ai.data.local.dao.AutonomousWorkDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Singleton
    @Provides
    fun provideT1000Database(
        @ApplicationContext context: Context
    ): T1000Database {
        return Room.databaseBuilder(
            context,
            T1000Database::class.java,
            "t1000_database"
        )
            .addMigrations(*T1000_MIGRATIONS)
            .build()
    }

    /**
     * The complete upgrade chain: one migration for every step from version 1 to the current
     * [T1000Database] version. It is exposed so a test can check that no step is skipped,
     * duplicated or out of order instead of trusting the call site.
     */
    internal val T1000_MIGRATIONS: Array<Migration> = arrayOf(
        ResearchMigration1To2(),
        ResearchMigration2To3(),
        AutonomousMissionMigration3To4(),
        GoalEngineMigration4To5(),
        SelfDevelopmentRunMigration5To6(),
        SelfDevelopmentRunMigration6To7(),
        SelfDevelopmentRunMigration7To8(),
        WorkflowDispatchClaimMigration8To9(),
        SelfDevelopmentRunMigration9To10(),
        ObjectiveGapDerivedMigration10To11(),
        SelfDevelopmentRunMigration11To12(),
        MemoryProvenanceMigration12To13(),
        TaskRecoveryMigration13To14(),
    )

    @Singleton
    @Provides
    fun provideMemoryDao(database: T1000Database) = database.memoryDao()

    @Singleton
    @Provides
    fun provideSkillDao(database: T1000Database) = database.skillDao()

    @Singleton
    @Provides
    fun provideAgentActionDao(database: T1000Database) = database.agentActionDao()

    @Singleton
    @Provides
    fun provideTaskHistoryDao(database: T1000Database) = database.taskHistoryDao()

    @Singleton
    @Provides
    fun provideMessageDao(database: T1000Database) = database.messageDao()

    @Singleton
    @Provides
    fun provideResearchDao(database: T1000Database) = database.researchDao()

    @Singleton
    @Provides
    fun provideAutonomousMissionDao(database: T1000Database): AutonomousMissionDao = database.autonomousMissionDao()

    @Singleton
    @Provides
    fun provideAutonomousWorkDao(database: T1000Database): AutonomousWorkDao = database.autonomousWorkDao()
}

internal class ResearchMigration1To2 : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS research_goals (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, topic TEXT NOT NULL, enabled INTEGER NOT NULL, intervalHours INTEGER NOT NULL, createdAt INTEGER NOT NULL, lastRunAt INTEGER)")
        db.execSQL("CREATE TABLE IF NOT EXISTS research_reports (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, goalId INTEGER NOT NULL, topic TEXT NOT NULL, status TEXT NOT NULL, summary TEXT NOT NULL, findings TEXT NOT NULL, sourcesJson TEXT NOT NULL, createdAt INTEGER NOT NULL, completedAt INTEGER, error TEXT, FOREIGN KEY(goalId) REFERENCES research_goals(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_research_reports_goalId ON research_reports(goalId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_research_reports_createdAt ON research_reports(createdAt)")
    }
}

internal class ResearchMigration2To3 : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE research_reports ADD COLUMN reviewedAt INTEGER")
    }
}

/** Adds mission state without changing existing research, memory, message, skill, or task-history rows. */
internal class AutonomousMissionMigration3To4 : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS autonomous_mission_state (id TEXT NOT NULL, mission TEXT NOT NULL, pursueEnabled INTEGER NOT NULL, activeObjectiveId INTEGER, currentActivity TEXT NOT NULL, nextObjective TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE TABLE IF NOT EXISTS autonomous_objectives (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, parentObjectiveId INTEGER, title TEXT NOT NULL, category TEXT NOT NULL, priority TEXT NOT NULL, status TEXT NOT NULL, requiresOwnerApproval INTEGER NOT NULL, researchGoalId INTEGER, sourceKey TEXT NOT NULL, evidence TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, completedAt INTEGER)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_autonomous_objectives_status ON autonomous_objectives(status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_autonomous_objectives_parentObjectiveId ON autonomous_objectives(parentObjectiveId)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_autonomous_objectives_sourceKey ON autonomous_objectives(sourceKey)")
    }
}

/**
 * Adds the durable task pipeline and activity log. Existing missions, objectives, research,
 * memories and task history are left untouched, so an upgrade resumes the same mission.
 */
internal class GoalEngineMigration4To5 : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS autonomous_tasks (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "objectiveId INTEGER NOT NULL, stage TEXT NOT NULL, title TEXT NOT NULL, status TEXT NOT NULL, " +
                "attemptCount INTEGER NOT NULL, maxAttempts INTEGER NOT NULL, dependsOnStage TEXT, leaseUntil INTEGER, " +
                "result TEXT NOT NULL, lastError TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, " +
                "startedAt INTEGER, finishedAt INTEGER)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_autonomous_tasks_objectiveId ON autonomous_tasks(objectiveId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_autonomous_tasks_status ON autonomous_tasks(status)")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_autonomous_tasks_objectiveId_stage " +
                "ON autonomous_tasks(objectiveId, stage)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS autonomous_activity_log (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "kind TEXT NOT NULL, objectiveId INTEGER, stage TEXT, message TEXT NOT NULL, detail TEXT NOT NULL, " +
                "createdAt INTEGER NOT NULL)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_autonomous_activity_log_createdAt ON autonomous_activity_log(createdAt)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_autonomous_activity_log_objectiveId ON autonomous_activity_log(objectiveId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_autonomous_activity_log_kind ON autonomous_activity_log(kind)")
    }
}

/**
 * Adds the checkpointed self-development run record. Existing missions, objectives, research,
 * memories, task history and the activity log are left untouched, so an upgrade resumes the same
 * mission. The previous `autonomous_tasks` stage table is deliberately left in place, unused: it
 * is no longer part of the schema and dropping it would only risk data for no benefit.
 */
/**
 * Adds the owner's fresh-run override to the run record. Existing runs default to false, so an
 * upgrade keeps reusing the run each commit already has instead of starting new ones.
 */
internal class SelfDevelopmentRunMigration6To7 : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE self_development_runs ADD COLUMN freshVerification INTEGER NOT NULL DEFAULT 0",
        )
    }
}

/**
 * Adds the run lease and the classified stop reason. Existing runs keep their recorded evidence;
 * a null lease means "nobody is working on it", which is exactly how an upgraded run behaves.
 */
internal class SelfDevelopmentRunMigration7To8 : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE self_development_runs ADD COLUMN leaseOwner TEXT")
        db.execSQL("ALTER TABLE self_development_runs ADD COLUMN leaseUntil INTEGER")
        db.execSQL("ALTER TABLE self_development_runs ADD COLUMN failureKind TEXT")
    }
}

internal class SelfDevelopmentRunMigration5To6 : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS self_development_runs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "objectiveId INTEGER NOT NULL, branch TEXT NOT NULL, status TEXT NOT NULL, candidateSha TEXT, " +
                "testResult TEXT NOT NULL, buildResult TEXT NOT NULL, gapKind TEXT, lastError TEXT NOT NULL, " +
                "starts INTEGER NOT NULL, startedAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, finishedAt INTEGER)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_self_development_runs_objectiveId " +
                "ON self_development_runs(objectiveId)",
        )
    }
}

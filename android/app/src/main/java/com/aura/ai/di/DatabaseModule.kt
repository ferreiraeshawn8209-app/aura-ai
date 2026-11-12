package com.aura.ai.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aura.ai.data.local.T1000Database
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
            .addMigrations(ResearchMigration1To2(), ResearchMigration2To3())
            .build()
    }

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

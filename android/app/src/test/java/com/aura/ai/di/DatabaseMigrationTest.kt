package com.aura.ai.di

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify

class DatabaseMigrationTest {
    @Test
    fun migration1To2CreatesResearchTablesAndIndexes() {
        val database = mock<SupportSQLiteDatabase>()

        ResearchMigration1To2().migrate(database)

        val statements = argumentCaptor<String>()
        verify(database, times(4)).execSQL(statements.capture())
        assertTrue(statements.allValues.any { it.contains("CREATE TABLE IF NOT EXISTS research_goals") })
        assertTrue(statements.allValues.any { it.contains("CREATE TABLE IF NOT EXISTS research_reports") })
        assertTrue(statements.allValues.any { it.contains("ON DELETE CASCADE") })
        assertTrue(statements.allValues.any { it.contains("index_research_reports_goalId") })
        assertTrue(statements.allValues.any { it.contains("index_research_reports_createdAt") })
    }

    @Test
    fun migration2To3AddsReviewTimestampWithoutRebuildingReports() {
        val database = mock<SupportSQLiteDatabase>()

        ResearchMigration2To3().migrate(database)

        val statement = argumentCaptor<String>()
        verify(database).execSQL(statement.capture())
        assertEquals("ALTER TABLE research_reports ADD COLUMN reviewedAt INTEGER", statement.firstValue)
    }
}

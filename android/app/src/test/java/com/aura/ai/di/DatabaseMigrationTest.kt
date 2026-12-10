package com.aura.ai.di

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aura.ai.data.local.MemoryProvenanceMigration12To13
import com.aura.ai.data.local.ObjectiveGapDerivedMigration10To11
import com.aura.ai.data.local.SelfDevelopmentRunMigration11To12
import com.aura.ai.data.local.TaskRecoveryMigration13To14
import com.aura.ai.data.local.SelfDevelopmentRunMigration9To10
import com.aura.ai.data.local.T1000_SCHEMA_VERSION
import com.aura.ai.data.local.WorkflowDispatchClaimMigration8To9
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.argThat
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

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

    @Test
    fun migration3To4AddsMissionTablesWithoutReplacingExistingData() {
        val database = mock<SupportSQLiteDatabase>()

        AutonomousMissionMigration3To4().migrate(database)

        val statements = argumentCaptor<String>()
        verify(database, times(5)).execSQL(statements.capture())
        assertTrue(statements.allValues.any { it.contains("CREATE TABLE IF NOT EXISTS autonomous_mission_state") })
        assertTrue(statements.allValues.any { it.contains("CREATE TABLE IF NOT EXISTS autonomous_objectives") })
        assertTrue(statements.allValues.any { it.contains("UNIQUE INDEX IF NOT EXISTS index_autonomous_objectives_sourceKey") })
    }

    @Test
    fun migration6To7AddsTheFreshRunFlagAndKeepsReuseAsTheDefault() {
        val database = mock<SupportSQLiteDatabase>()

        SelfDevelopmentRunMigration6To7().migrate(database)

        val statement = argumentCaptor<String>()
        verify(database).execSQL(statement.capture())
        assertEquals(
            "ALTER TABLE self_development_runs ADD COLUMN freshVerification INTEGER NOT NULL DEFAULT 0",
            statement.firstValue,
        )
        // Existing runs keep reuse as the default; no row is rewritten or dropped.
        assertTrue(!statement.firstValue.contains("DROP TABLE", ignoreCase = true))
        assertTrue(statement.firstValue.contains("DEFAULT 0"))
    }

    @Test
    fun migration5To6AddsTheCheckpointedRunTableWithoutDroppingExistingData() {
        val database = mock<SupportSQLiteDatabase>()

        SelfDevelopmentRunMigration5To6().migrate(database)

        val statements = argumentCaptor<String>()
        verify(database, times(2)).execSQL(statements.capture())
        assertTrue(statements.allValues.any { it.contains("CREATE TABLE IF NOT EXISTS self_development_runs") })
        assertTrue(
            statements.allValues.any {
                it.contains("UNIQUE INDEX IF NOT EXISTS index_self_development_runs_objectiveId")
            },
        )
        // The old stage table is left in place, unused: the migration never drops or rewrites data.
        assertTrue(statements.allValues.none { it.contains("autonomous_tasks") })
        assertTrue(statements.allValues.none { it.contains("DROP TABLE", ignoreCase = true) })
    }

    @Test
    fun migration7To8AddsTheLeaseAndTheClassifiedStopWithoutRewritingRuns() {
        val database = mock<SupportSQLiteDatabase>()

        SelfDevelopmentRunMigration7To8().migrate(database)

        val statements = argumentCaptor<String>()
        verify(database, times(3)).execSQL(statements.capture())
        assertTrue(statements.allValues.any { it == "ALTER TABLE self_development_runs ADD COLUMN leaseOwner TEXT" })
        assertTrue(statements.allValues.any { it == "ALTER TABLE self_development_runs ADD COLUMN leaseUntil INTEGER" })
        assertTrue(statements.allValues.any { it == "ALTER TABLE self_development_runs ADD COLUMN failureKind TEXT" })
        // A null lease is how an existing run reads after the upgrade: nobody is working on it.
        assertTrue(statements.allValues.none { it.contains("NOT NULL") })
        assertTrue(statements.allValues.none { it.contains("DROP", ignoreCase = true) })
        assertTrue(statements.allValues.none { it.contains("UPDATE ", ignoreCase = true) })
    }

    @Test
    fun migration4To5AddsTheTaskPipelineAndActivityLogWithoutDroppingData() {
        val database = mock<SupportSQLiteDatabase>()

        GoalEngineMigration4To5().migrate(database)

        val statements = argumentCaptor<String>()
        // The task table and its three indexes, then the activity log and its three indexes.
        verify(database, times(8)).execSQL(statements.capture())
        assertTrue(statements.allValues.any { it.contains("CREATE TABLE IF NOT EXISTS autonomous_tasks") })
        assertTrue(statements.allValues.any { it.contains("CREATE TABLE IF NOT EXISTS autonomous_activity_log") })
        assertTrue(
            statements.allValues.any {
                it.contains("UNIQUE INDEX IF NOT EXISTS index_autonomous_tasks_objectiveId_stage")
            },
        )
        assertTrue(statements.allValues.none { it.contains("DROP", ignoreCase = true) })
    }

    @Test
    fun migration8To9AddsOnlyTheDispatchClaimTable() {
        val database = mock<SupportSQLiteDatabase>()

        WorkflowDispatchClaimMigration8To9().migrate(database)

        val statements = argumentCaptor<String>()
        verify(database, times(2)).execSQL(statements.capture())
        assertTrue(statements.allValues.any { it.contains("CREATE TABLE IF NOT EXISTS workflow_dispatch_claims") })
        assertTrue(
            statements.allValues.any {
                it.contains("index_workflow_dispatch_claims_expiresAt")
            },
        )
        assertTrue(statements.allValues.none { it.contains("DROP", ignoreCase = true) })
    }

    @Test
    fun migration9To10AddsTheCapabilityColumnAndBackfillsIt() {
        val database = mock<SupportSQLiteDatabase>()
        val rows = mock<Cursor>()
        whenever(database.query("SELECT id, branch FROM self_development_runs")).thenReturn(rows)
        whenever(rows.getColumnIndexOrThrow("id")).thenReturn(0)
        whenever(rows.getColumnIndexOrThrow("branch")).thenReturn(1)
        whenever(rows.moveToNext()).thenReturn(true, false)
        whenever(rows.getString(1)).thenReturn("aura/self-dev-7-harden-memory-search")
        whenever(rows.getLong(0)).thenReturn(7L)

        SelfDevelopmentRunMigration9To10().migrate(database)

        verify(database).execSQL(
            "ALTER TABLE self_development_runs ADD COLUMN capability TEXT NOT NULL DEFAULT ''",
        )
        // The old row keeps its evidence and gains the key parsed from its review branch.
        verify(database).execSQL(
            eq("UPDATE self_development_runs SET capability = ? WHERE id = ?"),
            argThat { args ->
                args.size == 2 && args[0] == "harden-memory-search" && args[1] == 7L
            },
        )
    }

    @Test
    fun migration10To11AddsTheGapDerivedFlagAndBackfillsTheLegacyGapKeysOnce() {
        val database = mock<SupportSQLiteDatabase>()

        ObjectiveGapDerivedMigration10To11().migrate(database)

        val statements = argumentCaptor<String>()
        verify(database, times(2)).execSQL(statements.capture())
        assertEquals(
            "ALTER TABLE autonomous_objectives ADD COLUMN gapDerived INTEGER NOT NULL DEFAULT 0",
            statements.firstValue,
        )
        // This one-off backfill is the only place the legacy key format is still read.
        assertEquals(
            "UPDATE autonomous_objectives SET gapDerived = 1 WHERE sourceKey LIKE 'gap:%'",
            statements.secondValue,
        )
        assertTrue(statements.allValues.none { it.contains("DROP", ignoreCase = true) })
    }

    @Test
    fun migration11To12AddsTheInspectionEvidenceWithoutRewritingStoredRuns() {
        val database = mock<SupportSQLiteDatabase>()

        SelfDevelopmentRunMigration11To12().migrate(database)

        val statements = argumentCaptor<String>()
        verify(database, times(3)).execSQL(statements.capture())
        assertEquals(
            "ALTER TABLE self_development_runs ADD COLUMN inspectionBaseCommit TEXT",
            statements.firstValue,
        )
        assertEquals(
            "ALTER TABLE self_development_runs ADD COLUMN inspectionCommit TEXT",
            statements.secondValue,
        )
        // Every column is nullable, so an upgraded run records no evidence it never observed.
        assertEquals(
            "ALTER TABLE self_development_runs ADD COLUMN inspectionRecordedAt INTEGER",
            statements.thirdValue,
        )
        assertTrue(statements.allValues.none { it.contains("NOT NULL", ignoreCase = true) })
        assertTrue(statements.allValues.none { it.contains("UPDATE", ignoreCase = true) })
        assertTrue(statements.allValues.none { it.contains("DROP", ignoreCase = true) })
    }

    @Test
    fun migration12To13AddsMemoryLifecycleColumnsWithoutRewritingMemories() {
        val database = mock<SupportSQLiteDatabase>()

        MemoryProvenanceMigration12To13().migrate(database)

        val statements = argumentCaptor<String>()
        verify(database, times(7)).execSQL(statements.capture())
        assertEquals(
            "ALTER TABLE memory ADD COLUMN provenance TEXT NOT NULL DEFAULT 'USER_STATED'",
            statements.firstValue,
        )
        assertEquals(
            "ALTER TABLE memory ADD COLUMN status TEXT NOT NULL DEFAULT 'ACTIVE'",
            statements.allValues[2],
        )
        // New columns carry defaults, so every existing memory stays readable and active.
        assertTrue(statements.allValues.none { it.contains("UPDATE", ignoreCase = true) })
        assertTrue(statements.allValues.none { it.contains("DELETE", ignoreCase = true) })
        assertTrue(statements.allValues.none { it.contains("DROP", ignoreCase = true) })
    }

    @Test
    fun migration13To14AddsTaskRecoveryColumnsWithoutRewritingHistory() {
        val database = mock<SupportSQLiteDatabase>()

        TaskRecoveryMigration13To14().migrate(database)

        val statements = argumentCaptor<String>()
        verify(database, times(6)).execSQL(statements.capture())
        assertEquals(
            "ALTER TABLE task_history ADD COLUMN status TEXT NOT NULL DEFAULT 'COMPLETED'",
            statements.allValues[1],
        )
        assertEquals(
            "ALTER TABLE task_history ADD COLUMN completedStepsJson TEXT NOT NULL DEFAULT '[]'",
            statements.allValues[3],
        )
        // Old rows were written after a run ended, so they are not offered for resume,
        // and nothing is rewritten or deleted by the upgrade. "updatedAt" is a column name, so
        // the check looks for a real UPDATE statement, not for the letters.
        assertTrue(statements.allValues.none { it.contains("UPDATE ", ignoreCase = true) })
        assertTrue(statements.allValues.none { it.contains("DELETE", ignoreCase = true) })
        assertTrue(statements.allValues.none { it.contains("DROP", ignoreCase = true) })
    }

    @Test
    fun theMigrationChainIsRegisteredInOrderFromVersionOneToTheCurrentVersion() {
        val migrations = DatabaseModule.T1000_MIGRATIONS

        assertEquals(13, migrations.size)
        migrations.forEachIndexed { index, migration ->
            assertEquals("step ${index + 1}", index + 1, migration.startVersion)
            assertEquals("step ${index + 1}", index + 2, migration.endVersion)
        }
        // The chain ends at the recorded schema version, so no installed version is stranded.
        assertEquals(T1000_SCHEMA_VERSION, migrations.last().endVersion)
    }
}

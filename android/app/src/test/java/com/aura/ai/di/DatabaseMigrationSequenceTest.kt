package com.aura.ai.di

import androidx.room.Room
import androidx.room.migration.Migration
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aura.ai.data.local.MemoryProvenanceMigration12To13
import com.aura.ai.data.local.ObjectiveGapDerivedMigration10To11
import com.aura.ai.data.local.ObjectiveTableV10
import com.aura.ai.data.local.SelfDevelopmentRunMigration11To12
import com.aura.ai.data.local.SelfDevelopmentRunMigration9To10
import com.aura.ai.data.local.T1000Database
import com.aura.ai.data.local.TaskRecoveryMigration13To14
import com.aura.ai.data.local.entity.MemoryEntity
import com.aura.ai.data.local.entity.ResearchGoalEntity
import com.aura.ai.data.local.entity.ResearchReportEntity
import com.aura.ai.data.local.WorkflowDispatchClaimMigration8To9
import com.aura.ai.data.local.entity.AutonomousActivityEntity
import com.aura.ai.data.local.entity.AutonomousObjectiveEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunStatus
import com.aura.ai.data.local.entity.WorkflowDispatchClaimEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Real sequential upgrades of a database that already holds work in progress: 5→6→7→8→9→10→11,
 * 6→7→8→9→10→11, 7→8→9→10→11 and 8→9→10→11.
 *
 * Each case builds the current schema with Room, rewinds only the tables a version did not have
 * yet, writes realistic rows, sets the recorded version back, and reopens with the real migration
 * chain. Room then validates the complete schema, so a missing column, a wrong type or a lost row
 * fails here rather than on the owner's phone.
 *
 * This is Robolectric's SQLite, not a device. It runs the same Room and migration code, but the
 * platform SQLite build differs, so a device upgrade remains a separate acceptance step.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DatabaseMigrationSequenceTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun deleteAnyLeftover() {
        DATABASES.forEach(context::deleteDatabase)
    }

    @After
    fun deleteDatabases() {
        DATABASES.forEach(context::deleteDatabase)
    }

    @Test
    fun aVersionFiveDatabaseUpgradesThroughSixSevenEightAndNine() = runBlocking {
        val before = Room.databaseBuilder(context, T1000Database::class.java, V5)
            .addMigrations(*UP_TO_EIGHT)
            .build()
        seedObjectiveAndActivity(before)
        before.openHelper.writableDatabase.apply {
            // A v5 install has no run table at all: 5→6 creates it.
            ObjectiveTableV10.rewind(this)
            execSQL("DROP TABLE IF EXISTS self_development_runs")
            execSQL("DROP TABLE IF EXISTS workflow_dispatch_claims")
            version = 5
            assertEquals(5, version)
        }
        before.close()

        val upgraded = upgrade(V5)
        try {
            // Work recorded before the upgrade is still there.
            assertNotNull(upgraded.autonomousMissionDao().objective(seededObjectiveId))
            // 10 → 11 adds the gap-derived flag; a planned row keeps the default, not a gap.
            assertFalse(upgraded.autonomousMissionDao().objective(seededObjectiveId)!!.gapDerived)
            val activity = upgraded.autonomousWorkDao().observeRecentActivity(5).first()
            assertEquals("Mission cycle kept the owner's objective.", activity.first().message)

            // The run table the chain created accepts a run and can lease it.
            val dao = upgraded.autonomousWorkDao()
            val id = dao.insertRun(newRun())
            assertTrue(id > 0)
            assertEquals(1, dao.claimRun(id, "attempt-a", 10_000, 3_000))
            assertEquals(1, dao.insertDispatchClaim(claim("acme/app/1/main/sha")))
        } finally {
            upgraded.close()
        }
    }

    @Test
    fun aVersionSixDatabaseKeepsItsRunThroughSevenEightAndNine() = runBlocking {
        val before = Room.databaseBuilder(context, T1000Database::class.java, V6)
            .addMigrations(*UP_TO_EIGHT)
            .build()
        seedObjectiveAndActivity(before)
        before.autonomousWorkDao().insertRun(newRun())
        before.openHelper.writableDatabase.apply {
            rewindRunsTo(V6_RUNS_TABLE)
            ObjectiveTableV10.rewind(this)
            execSQL("DROP TABLE IF EXISTS workflow_dispatch_claims")
            version = 6
            assertEquals(6, version)
        }
        before.close()

        val upgraded = upgrade(V6)
        try {
            val run = upgraded.autonomousWorkDao().runFor(seededObjectiveId)
            assertNotNull(run)
            // 6→7 added the fresh-run flag with a default, so the row keeps meaning what it did.
            assertFalse(run!!.freshVerification)
            assertEquals(SHA, run.candidateSha)
            assertEquals(SelfDevelopmentRunStatus.RUNNING.name, run.status)
            // 9 → 10 backfills the capability key from the review branch.
            assertEquals("harden-memory-search", run.capability)
            // 7→8 added the lease columns; an upgraded row starts unleased and claimable.
            assertNull(run.leaseOwner)
            assertEquals(1, upgraded.autonomousWorkDao().claimRun(run.id, "attempt-a", 10_000, 3_000))
        } finally {
            upgraded.close()
        }
    }

    @Test
    fun aVersionSevenDatabaseKeepsItsBlockedRunThroughEightAndNine() = runBlocking {
        val before = Room.databaseBuilder(context, T1000Database::class.java, V7)
            .addMigrations(*UP_TO_EIGHT)
            .build()
        seedObjectiveAndActivity(before)
        before.autonomousWorkDao().insertRun(
            newRun().copy(
                status = SelfDevelopmentRunStatus.BLOCKED.name,
                gapKind = "TESTS_FAILED",
                lastError = "2 test(s) failed at abcdef123456",
                finishedAt = 2_000,
            ),
        )
        before.openHelper.writableDatabase.apply {
            rewindRunsTo(V7_RUNS_TABLE)
            ObjectiveTableV10.rewind(this)
            execSQL("DROP TABLE IF EXISTS workflow_dispatch_claims")
            version = 7
            assertEquals(7, version)
        }
        before.close()

        val upgraded = upgrade(V7)
        try {
            val run = upgraded.autonomousWorkDao().runFor(seededObjectiveId)
            assertNotNull(run)
            // The owner's stop reason and its gap survive the two upgrades untouched.
            assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, run!!.status)
            assertEquals("TESTS_FAILED", run.gapKind)
            assertEquals("2 test(s) failed at abcdef123456", run.lastError)
            assertNull(run.failureKind)
            assertNull(run.leaseOwner)
        } finally {
            upgraded.close()
        }
    }

    @Test
    fun aVersionEightDatabaseGainsOnlyTheDispatchClaimAndKeepsItsLease() = runBlocking {
        val before = Room.databaseBuilder(context, T1000Database::class.java, V8)
            .addMigrations(*UP_TO_EIGHT)
            .build()
        seedObjectiveAndActivity(before)
        val gapObjective = queueGapObjective(before)
        val id = before.autonomousWorkDao().insertRun(newRun())
        before.autonomousWorkDao().claimRun(id, "attempt-a", 9_000, 3_000)
        before.openHelper.writableDatabase.apply {
            // Rebuild the run and objective tables as v8: the 9 → 10 capability column and the
            // 10 → 11 origin column did not exist yet.
            rewindRunsTo(V8_RUNS_TABLE)
            ObjectiveTableV10.rewind(this)
            execSQL("DROP TABLE IF EXISTS workflow_dispatch_claims")
            version = 8
            assertEquals(8, version)
        }
        before.close()

        val upgraded = upgrade(V8)
        try {
            val run = upgraded.autonomousWorkDao().runFor(seededObjectiveId)
            assertNotNull(run)
            // A live lease is not reset by an upgrade: the attempt that holds it keeps the run.
            assertEquals("attempt-a", run!!.leaseOwner)
            assertEquals(9_000L, run.leaseUntil!!)
            assertEquals("harden-memory-search", run.capability)
            // 10 → 11 backfills the legacy key once, so the queued gap objective keeps its
            // provenance and the loop guard still recognises it after the upgrade.
            assertTrue(upgraded.autonomousMissionDao().objective(gapObjective)!!.gapDerived)
            // 11 → 12 adds the inspection evidence as nullable columns: an upgraded run
            // records none, so the next retry inspects instead of reusing something unseen.
            assertNull(run.inspectionBaseCommit)
            assertNull(run.inspectionCommit)
            assertNull(run.inspectionRecordedAt)
            // A planned row is not turned into a gap-derived one by the same backfill.
            assertFalse(upgraded.autonomousMissionDao().objective(seededObjectiveId)!!.gapDerived)
            assertEquals(1, upgraded.autonomousWorkDao().insertDispatchClaim(claim("acme/app/2/main/sha")))
        } finally {
            upgraded.close()
        }
    }

    @Test
    fun aVersionOneDatabaseKeepsItsMemoryThroughEveryUpgrade() = runBlocking {
        val before = Room.databaseBuilder(context, T1000Database::class.java, V1).build()
        val id = before.memoryDao().insertMemory(
            MemoryEntity(type = "FACT", content = "The owner's saved fact", importance = 7),
        )
        before.openHelper.writableDatabase.apply {
            // A v1 install has the memory table only: every later table did not exist yet.
            V1_ABSENT_TABLES.forEach { execSQL("DROP TABLE IF EXISTS $it") }
            version = 1
            assertEquals(1, version)
        }
        before.close()

        val upgraded = upgrade(V1)
        try {
            // 1 → … → 10 recreates every later table and leaves the saved memory intact.
            assertEquals("The owner's saved fact", upgraded.memoryDao().getMemoryById(id)?.content)
        } finally {
            upgraded.close()
        }
    }

    @Test
    fun aVersionThreeDatabaseKeepsItsResearchThroughEveryUpgrade() = runBlocking {
        val before = Room.databaseBuilder(context, T1000Database::class.java, V3).build()
        val goal = before.researchDao().insertGoal(ResearchGoalEntity(topic = "Longevity"))
        before.researchDao().insertReport(
            ResearchReportEntity(
                goalId = goal,
                topic = "Longevity",
                status = "COMPLETE",
                summary = "Findings",
                reviewedAt = 1_000,
            ),
        )
        before.openHelper.writableDatabase.apply {
            V3_ABSENT_TABLES.forEach { execSQL("DROP TABLE IF EXISTS $it") }
            version = 3
            assertEquals(3, version)
        }
        before.close()

        val upgraded = upgrade(V3)
        try {
            assertEquals("Longevity", upgraded.researchDao().getGoal(goal)?.topic)
            val report = upgraded.researchDao().latestReportForGoal(goal)
            assertNotNull(report)
            assertEquals("Findings", report!!.summary)
            assertEquals(1_000L, report.reviewedAt)
        } finally {
            upgraded.close()
        }
    }

    private fun upgrade(name: String): T1000Database = Room.databaseBuilder(context, T1000Database::class.java, name)
        .addMigrations(*MIGRATIONS)
        .build()

    /** The id the objective actually got; a fresh table does not start at any fixed number. */
    private var seededObjectiveId = 0L

    private suspend fun seedObjectiveAndActivity(database: T1000Database) {
        seededObjectiveId = database.autonomousMissionDao().insertObjective(
            AutonomousObjectiveEntity(
                title = "Harden memory search",
                category = "SELF_DEVELOPMENT",
                priority = "NORMAL",
                requiresOwnerApproval = true,
                sourceKey = "self-dev:harden-memory-search",
                evidence = "Owner approved the verification.",
            ),
        )
        database.autonomousWorkDao().insertActivity(
            AutonomousActivityEntity(
                kind = "DECISION",
                objectiveId = seededObjectiveId,
                stage = "RUN",
                message = "Mission cycle kept the owner's objective.",
                detail = "",
            ),
        )
    }

    /** Queues a gap-derived objective as the repository would, before the origin column existed. */
    private suspend fun queueGapObjective(database: T1000Database): Long =
        database.autonomousMissionDao().insertObjective(
            AutonomousObjectiveEntity(
                title = "Make the candidate branch verifiable",
                category = "SELF_DEVELOPMENT",
                priority = "NORMAL",
                requiresOwnerApproval = true,
                sourceKey = "gap:unverified_candidate:aura/self-dev-3-make-the-candidate-branch-verifiable",
                evidence = "The candidate branch did not resolve.",
            ),
        )

    /** Replaces the run table with the exact shape [version] had, keeping any rows. */
    private fun androidx.sqlite.db.SupportSQLiteDatabase.rewindRunsTo(table: String) {
        execSQL("ALTER TABLE self_development_runs RENAME TO self_development_runs_upgrade")
        execSQL("DROP INDEX IF EXISTS index_self_development_runs_objectiveId")
        execSQL(table)
        val columns = when (table) {
            V6_RUNS_TABLE -> V6_COLUMNS
            V7_RUNS_TABLE -> V7_COLUMNS
            else -> V8_COLUMNS
        }
        execSQL(
            "INSERT INTO self_development_runs ($columns) SELECT $columns FROM self_development_runs_upgrade",
        )
        execSQL("DROP TABLE self_development_runs_upgrade")
        execSQL(
            "CREATE UNIQUE INDEX index_self_development_runs_objectiveId " +
                "ON self_development_runs(objectiveId)",
        )
    }

    private fun newRun() = SelfDevelopmentRunEntity(
        objectiveId = seededObjectiveId,
        branch = "aura/self-dev-5-harden-memory-search",
        status = SelfDevelopmentRunStatus.RUNNING.name,
        candidateSha = SHA,
        testResult = "",
        buildResult = "",
        starts = 1,
        startedAt = 1_000,
        updatedAt = 1_000,
    )

    private fun claim(key: String) = WorkflowDispatchClaimEntity(
        claimKey = key,
        holder = "attempt-a",
        claimedAt = 1_000,
        expiresAt = 2_000,
    )

    private companion object {
        const val V1 = "migration-sequence-1.db"
        const val V3 = "migration-sequence-3.db"
        const val V5 = "migration-sequence-5.db"
        const val V6 = "migration-sequence-6.db"
        const val V7 = "migration-sequence-7.db"
        const val V8 = "migration-sequence-8.db"
        val DATABASES = listOf(V1, V3, V5, V6, V7, V8)

        /** Every table a v1 install did not have, newest last so foreign keys drop first. */
        val V1_ABSENT_TABLES = listOf(
            "research_reports",
            "research_goals",
            "autonomous_mission_state",
            "autonomous_objectives",
            "autonomous_tasks",
            "autonomous_activity_log",
            "self_development_runs",
            "workflow_dispatch_claims",
        )

        /** Every table added after v3. */
        val V3_ABSENT_TABLES = V1_ABSENT_TABLES.drop(2)

        const val SHA = "abcdef1234567890abcdef1234567890abcdef12"

        val UP_TO_EIGHT: Array<Migration> = arrayOf(
            ResearchMigration1To2(),
            ResearchMigration2To3(),
            AutonomousMissionMigration3To4(),
            GoalEngineMigration4To5(),
            SelfDevelopmentRunMigration5To6(),
            SelfDevelopmentRunMigration6To7(),
            SelfDevelopmentRunMigration7To8(),
        )

        val MIGRATIONS: Array<Migration> =
            UP_TO_EIGHT + WorkflowDispatchClaimMigration8To9() +
                SelfDevelopmentRunMigration9To10() + ObjectiveGapDerivedMigration10To11() +
                SelfDevelopmentRunMigration11To12() + MemoryProvenanceMigration12To13() +
                TaskRecoveryMigration13To14()


        const val V6_COLUMNS =
            "id, objectiveId, branch, status, candidateSha, testResult, buildResult, gapKind, " +
                "lastError, starts, startedAt, updatedAt, finishedAt"

        const val V7_COLUMNS = "$V6_COLUMNS, freshVerification"

        /** The v8 shape: the 7 → 8 lease and failure-class columns, without capability. */
        const val V8_COLUMNS = "$V7_COLUMNS, leaseOwner, leaseUntil, failureKind"

        /** The table a v6 install has: the 5→6 shape, before 6→7 added the fresh-run flag. */
        const val V6_RUNS_TABLE =
            "CREATE TABLE IF NOT EXISTS self_development_runs (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, objectiveId INTEGER NOT NULL, " +
                "branch TEXT NOT NULL, status TEXT NOT NULL, candidateSha TEXT, " +
                "testResult TEXT NOT NULL, buildResult TEXT NOT NULL, gapKind TEXT, " +
                "lastError TEXT NOT NULL, starts INTEGER NOT NULL, startedAt INTEGER NOT NULL, " +
                "updatedAt INTEGER NOT NULL, finishedAt INTEGER)"

        const val V7_RUNS_TABLE =
            "CREATE TABLE IF NOT EXISTS self_development_runs (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, objectiveId INTEGER NOT NULL, " +
                "branch TEXT NOT NULL, status TEXT NOT NULL, candidateSha TEXT, " +
                "testResult TEXT NOT NULL, buildResult TEXT NOT NULL, gapKind TEXT, " +
                "lastError TEXT NOT NULL, starts INTEGER NOT NULL, startedAt INTEGER NOT NULL, " +
                "updatedAt INTEGER NOT NULL, finishedAt INTEGER, " +
                "freshVerification INTEGER NOT NULL DEFAULT 0)"

        const val V8_RUNS_TABLE =
            "CREATE TABLE IF NOT EXISTS self_development_runs (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, objectiveId INTEGER NOT NULL, " +
                "branch TEXT NOT NULL, status TEXT NOT NULL, candidateSha TEXT, " +
                "testResult TEXT NOT NULL, buildResult TEXT NOT NULL, gapKind TEXT, " +
                "lastError TEXT NOT NULL, starts INTEGER NOT NULL, startedAt INTEGER NOT NULL, " +
                "updatedAt INTEGER NOT NULL, finishedAt INTEGER, " +
                "freshVerification INTEGER NOT NULL DEFAULT 0, leaseOwner TEXT, leaseUntil INTEGER, " +
                "failureKind TEXT)"
    }
}

package com.aura.ai.agent.task

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aura.ai.agent.Observation
import com.aura.ai.agent.Plan
import com.aura.ai.agent.PlanStep
import com.aura.ai.data.local.T1000Database
import com.aura.ai.data.local.dao.TaskHistoryDao
import com.aura.ai.data.local.entity.TaskOutcome
import com.aura.ai.data.local.entity.TaskRunStatus
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The resume offer, exercised against a real in-memory Room database instead of a fake.
 *
 * The question is what the phone shows after a kill, so the SQL decides it: a run is offered only
 * while its row is `RUNNING`, and only one row can be `RUNNING` at a time.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RoomTaskCheckpointStoreTest {
    private lateinit var database: T1000Database
    private lateinit var dao: TaskHistoryDao
    private lateinit var store: RoomTaskCheckpointStore

    private val plan = Plan(
        steps = listOf(
            PlanStep(0, "Check the battery", "device_status"),
            PlanStep(1, "Read the price", "demo_market_price"),
        ),
    )

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            T1000Database::class.java,
        ).allowMainThreadQueries().build()
        dao = database.taskHistoryDao()
        store = RoomTaskCheckpointStore(dao, Json { ignoreUnknownKeys = true; isLenient = true })
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun aKilledRunIsOfferedAgainWithOnlyItsFinishedSteps() = runBlocking {
        val id = store.start("Battery then price", "Battery and price", plan, startedAt = 100L, now = 100L)
        store.recordStep(id, stepIndex = 0, Observation(0, true, "Battery 80%"), now = 200L)

        // A new process reads the same row: nothing else marks it interrupted.
        val offered = RoomTaskCheckpointStore(dao, Json).findInterrupted()

        assertEquals(id, offered?.taskId)
        assertEquals(listOf(0), offered?.completedStepIndexes)
        assertEquals(listOf(1), offered?.remainingSteps()?.map { it.index })
        assertEquals("1 of 2 steps finished.", offered?.progressText())
    }

    @Test
    fun aRunKilledInsideAStepIsNotAskedToRepeatThatStep() = runBlocking {
        val id = store.start("Battery then price", "Battery and price", plan, startedAt = 100L, now = 100L)
        store.recordStep(id, stepIndex = 0, Observation(0, true, "Battery 80%"), now = 200L)
        // The app died while step 1 was running, before its result was saved.
        store.recordStepStart(id, stepIndex = 1, now = 300L)

        val offered = store.findInterrupted()

        assertEquals(1, offered?.interruptedStepIndex)
        assertEquals(emptyList<Int>(), offered?.remainingSteps()?.map { it.index })
        assertEquals(listOf(0), offered?.completedStepIndexes)
    }

    @Test
    fun aStepThatFinishedSavingItsResultIsNotReportedAsInterrupted() = runBlocking {
        val id = store.start("Battery then price", "Battery and price", plan, startedAt = 100L, now = 100L)
        store.recordStepStart(id, stepIndex = 0, now = 150L)
        store.recordStep(id, stepIndex = 0, Observation(0, true, "Battery 80%"), now = 200L)

        assertNull(store.findInterrupted()?.interruptedStepIndex)
    }

    @Test
    fun aFinishedRunIsNeverOffered() = runBlocking {
        val id = store.start("Battery then price", "Battery and price", plan, startedAt = 100L, now = 100L)
        store.finish(
            taskId = id,
            status = TaskRunStatus.COMPLETED,
            outcome = TaskOutcome.SUCCESS,
            transcript = "Battery 80%, price 100000",
            observations = listOf(Observation(0, true, "Battery 80%"), Observation(1, true, "Price 100000")),
            completedStepIndexes = listOf(0, 1),
            now = 300L,
        )

        assertNull(store.findInterrupted())
        assertEquals(300L, dao.byId(id)?.finishedAt)
    }

    @Test
    fun aStoppedOrDiscardedRunIsNeverOfferedAndCanBeDeletedLater() = runBlocking {
        val stopped = store.start("Stopped run", "Stopped run", plan, startedAt = 100L, now = 100L)
        store.retire(stopped, TaskRunStatus.CANCELLED, now = 200L)

        val discarded = store.start("Discarded run", "Discarded run", plan, startedAt = 300L, now = 300L)
        store.retire(discarded, TaskRunStatus.DISCARDED, now = 400L)

        assertNull(store.findInterrupted())
        assertEquals(200L, dao.byId(stopped)?.finishedAt)
        assertEquals(400L, dao.byId(discarded)?.finishedAt)

        // Retention can now clean both up.
        dao.deleteFinishedBefore(cutoff = 500L)
        assertNull(dao.byId(stopped))
        assertNull(dao.byId(discarded))
    }

    @Test
    fun onlyOneRunIsEverRunningSoAnOldTaskCannotSurfaceLater() = runBlocking {
        val first = store.start("First task", "First task", plan, startedAt = 100L, now = 100L)
        val second = store.start("Second task", "Second task", plan, startedAt = 200L, now = 200L)

        val offered = store.findInterrupted()

        assertEquals(second, offered?.taskId)
        assertEquals(TaskRunStatus.CANCELLED.name, dao.byId(first)?.status)
        assertTrue("the retired row must be deletable later", (dao.byId(first)?.finishedAt ?: 0L) > 0L)
    }

    @Test
    fun retentionNeverDeletesARunThatIsStillRunning() = runBlocking {
        val id = store.start("Still running", "Still running", plan, startedAt = 100L, now = 100L)

        dao.deleteFinishedBefore(cutoff = Long.MAX_VALUE)

        assertEquals(id, store.findInterrupted()?.taskId)
    }

    @Test
    fun recordingTheSameStepTwiceKeepsOneResult() = runBlocking {
        val id = store.start("Battery then price", "Battery and price", plan, startedAt = 100L, now = 100L)
        store.recordStep(id, stepIndex = 0, Observation(0, true, "Battery 80%"), now = 200L)
        store.recordStep(id, stepIndex = 0, Observation(0, true, "Battery 79%"), now = 300L)

        val offered = store.findInterrupted()

        assertEquals(listOf(0), offered?.completedStepIndexes)
        assertEquals(1, offered?.observations?.size)
    }

    @Test
    fun aRetiredRunCannotGoBackToRunning() = runBlocking {
        val id = store.start("Battery then price", "Battery and price", plan, startedAt = 100L, now = 100L)
        store.retire(id, TaskRunStatus.CANCELLED, now = 200L)

        val failed = runCatching { store.retire(id, TaskRunStatus.RUNNING, now = 300L) }

        assertTrue(failed.isFailure)
        assertEquals(TaskRunStatus.CANCELLED.name, dao.byId(id)?.status)
    }
}

package com.aura.ai.agent.task

import com.aura.ai.agent.Observation
import com.aura.ai.agent.Plan
import com.aura.ai.data.local.dao.TaskHistoryDao
import com.aura.ai.data.local.entity.TaskHistoryEntity
import com.aura.ai.data.local.entity.TaskOutcome
import com.aura.ai.data.local.entity.TaskRunStatus
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Saves the state of a running chat task in the existing `task_history` table.
 *
 * One row is the task: its request, the understanding, the plan, the completed step indexes and
 * their observations. Progress is written after every step, so a process kill leaves a row that
 * says exactly what already happened.
 */
interface TaskCheckpointStore {
    /** Create the row for a new run. Any older unfinished row is retired first. */
    suspend fun start(
        request: String,
        objective: String,
        plan: Plan,
        startedAt: Long,
        now: Long = System.currentTimeMillis(),
    ): Long

    /** Save the plan of a new attempt. */
    suspend fun replacePlan(taskId: Long, plan: Plan, now: Long = System.currentTimeMillis())

    /**
     * Mark the step that is about to run. If the process dies mid-step, the saved index proves the
     * action may already have happened, so resume reports it instead of repeating it.
     */
    suspend fun recordStepStart(taskId: Long, stepIndex: Int, now: Long = System.currentTimeMillis())

    /** Record one finished step. Repeated calls for the same index are ignored. */
    suspend fun recordStep(
        taskId: Long,
        stepIndex: Int,
        observation: Observation,
        now: Long = System.currentTimeMillis(),
    )

    /** Close the run. Only [TaskRunStatus.RUNNING] rows are ever offered for resume. */
    suspend fun finish(
        taskId: Long,
        status: TaskRunStatus,
        outcome: TaskOutcome,
        transcript: String,
        observations: List<Observation>,
        completedStepIndexes: List<Int>,
        now: Long = System.currentTimeMillis(),
    )

    /**
     * End the run for good without a result: [TaskRunStatus.CANCELLED] when the owner stopped it,
     * [TaskRunStatus.DISCARDED] when the owner dropped the resume offer. The row stays in history
     * but is never offered again.
     */
    suspend fun retire(taskId: Long, status: TaskRunStatus, now: Long = System.currentTimeMillis())

    /** The newest run that started and never finished, if any. */
    suspend fun findInterrupted(): TaskCheckpoint?
}

@Singleton
class RoomTaskCheckpointStore @Inject constructor(
    private val dao: TaskHistoryDao,
    private val json: Json,
) : TaskCheckpointStore {

    override suspend fun start(
        request: String,
        objective: String,
        plan: Plan,
        startedAt: Long,
        now: Long,
    ): Long {
        // Retire first: if the process dies between these two statements, no row claims to be
        // running, so nothing is offered. Two RUNNING rows would let an old run surface later.
        dao.retireRunning(now)
        return dao.insert(
            TaskHistoryEntity(
                request = request,
                planJson = encodePlan(plan),
                // While the run is going this column holds the observed results. The transcript
                // replaces it when the run finishes, which is what learning reads.
                outcomeJson = encodeObservations(emptyList()),
                outcome = TaskOutcome.PARTIAL,
                startedAt = startedAt,
                finishedAt = 0L,
                objective = objective.take(400),
                status = TaskRunStatus.RUNNING.name,
                currentStepIndex = -1,
                completedStepsJson = encodeInts(emptyList()),
                updatedAt = now,
            ),
        )
    }

    override suspend fun replacePlan(taskId: Long, plan: Plan, now: Long) {
        dao.updatePlan(taskId, encodePlan(plan), now)
    }

    override suspend fun recordStepStart(taskId: Long, stepIndex: Int, now: Long) {
        dao.saveStepStart(taskId, stepIndex, now)
    }

    override suspend fun recordStep(taskId: Long, stepIndex: Int, observation: Observation, now: Long) {
        val row = dao.byId(taskId) ?: return
        val completed = decodeInts(row.completedStepsJson)
        if (stepIndex in completed) return
        val observations = decodeObservations(row.outcomeJson).filter { it.stepIndex != observation.stepIndex } + observation
        // One statement: a kill can never leave a step marked finished without its observation.
        dao.saveStepProgress(
            id = taskId,
            currentStepIndex = stepIndex,
            completedStepsJson = encodeInts(completed + stepIndex),
            observationsJson = encodeObservations(observations),
            updatedAt = now,
        )
    }

    override suspend fun finish(
        taskId: Long,
        status: TaskRunStatus,
        outcome: TaskOutcome,
        transcript: String,
        observations: List<Observation>,
        completedStepIndexes: List<Int>,
        now: Long,
    ) {
        dao.finish(
            id = taskId,
            status = status.name,
            outcomeJson = transcript.take(8000),
            outcome = outcome,
            currentStepIndex = completedStepIndexes.maxOrNull() ?: -1,
            completedStepsJson = encodeInts(completedStepIndexes),
            updatedAt = now,
            finishedAt = now,
        )
    }

    override suspend fun retire(taskId: Long, status: TaskRunStatus, now: Long) {
        check(status != TaskRunStatus.RUNNING) { "A retired run cannot go back to RUNNING." }
        dao.retire(taskId, status.name, now)
    }

    override suspend fun findInterrupted(): TaskCheckpoint? {
        val row = dao.latestWithStatus(TaskRunStatus.RUNNING.name) ?: return null
        val plan = runCatching { json.decodeFromString(Plan.serializer(), row.planJson) }.getOrNull() ?: return null
        if (plan.steps.isEmpty()) return null
        val completed = decodeInts(row.completedStepsJson)
        return TaskCheckpoint(
            taskId = row.id,
            request = row.request,
            objective = row.objective.ifBlank { row.request },
            plan = plan,
            observations = decodeObservations(row.outcomeJson),
            completedStepIndexes = completed,
            // A step that started but never saved its result may have acted already.
            interruptedStepIndex = row.currentStepIndex.takeIf { it >= 0 && it !in completed },
        )
    }

    private fun encodePlan(plan: Plan): String =
        runCatching { json.encodeToString(Plan.serializer(), plan) }.getOrDefault("{\"steps\":[]}")

    private fun encodeObservations(observations: List<Observation>): String =
        runCatching { json.encodeToString(ListSerializer(Observation.serializer()), observations) }.getOrDefault("[]")

    private fun decodeObservations(raw: String): List<Observation> {
        val parsed: Result<List<Observation>> = runCatching {
            json.decodeFromString(ListSerializer(Observation.serializer()), raw)
        }
        return parsed.getOrDefault(emptyList())
    }

    private fun encodeInts(values: List<Int>): String =
        values.distinct().sorted().joinToString(prefix = "[", postfix = "]", separator = ",")

    /** [encodeInts] writes a plain JSON array of integers, so reading it needs no serializer. */
    private fun decodeInts(raw: String): List<Int> =
        raw.trim()
            .removePrefix("[")
            .removeSuffix("]")
            .split(',')
            .mapNotNull { it.trim().toIntOrNull() }
}

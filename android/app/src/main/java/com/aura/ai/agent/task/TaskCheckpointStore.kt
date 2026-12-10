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
 * the conversation that led to it. Progress is written after every step, so a process kill leaves
 * a row that says exactly what already happened.
 */
interface TaskCheckpointStore {
    /** Create the row for a new run and retire any older unfinished row. */
    suspend fun start(
        request: String,
        objective: String,
        successCriteria: List<String>,
        plan: Plan,
        context: List<TaskContextTurn>,
        startedAt: Long,
        now: Long = System.currentTimeMillis(),
    ): Long

    /** Save the plan of a new attempt. */
    suspend fun replacePlan(taskId: Long, plan: Plan, now: Long = System.currentTimeMillis())

    /** Record one finished step. Repeated calls for the same index are ignored. */
    suspend fun recordStep(
        taskId: Long,
        stepIndex: Int,
        observation: Observation,
        now: Long = System.currentTimeMillis(),
    )

    suspend fun finish(
        taskId: Long,
        status: TaskRunStatus,
        outcome: TaskOutcome,
        transcript: String,
        observations: List<Observation>,
        completedStepIndexes: List<Int>,
        now: Long = System.currentTimeMillis(),
    )

    /** The owner stopped the run: it must not be offered for resume. */
    suspend fun cancel(taskId: Long, now: Long = System.currentTimeMillis())

    /** The owner dismissed the resume offer. */
    suspend fun discard(taskId: Long, now: Long = System.currentTimeMillis())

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
        successCriteria: List<String>,
        plan: Plan,
        context: List<TaskContextTurn>,
        startedAt: Long,
        now: Long,
    ): Long {
        val id = dao.insert(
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
                contextJson = encodeContext(context),
                updatedAt = now,
            ),
        )
        // Only one unfinished task is offered at a time; an older one is retired, not deleted.
        dao.cancelOtherRunning(keepId = id, now = now)
        return id
    }

    override suspend fun replacePlan(taskId: Long, plan: Plan, now: Long) {
        dao.updatePlan(taskId, encodePlan(plan), now)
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
            completedStepsJson = encodeInts(completedStepIndexes.distinct().sorted()),
            updatedAt = now,
            finishedAt = now,
        )
    }

    override suspend fun cancel(taskId: Long, now: Long) {
        dao.updateStatus(taskId, TaskRunStatus.CANCELLED.name, now)
    }

    override suspend fun discard(taskId: Long, now: Long) {
        dao.updateStatus(taskId, TaskRunStatus.DISCARDED.name, now)
    }

    override suspend fun findInterrupted(): TaskCheckpoint? {
        val row = dao.latestWithStatus(TaskRunStatus.RUNNING.name) ?: return null
        val plan = runCatching { json.decodeFromString(Plan.serializer(), row.planJson) }.getOrNull() ?: return null
        if (plan.steps.isEmpty()) return null
        val objective = row.objective.ifBlank { row.request }
        return TaskCheckpoint(
            taskId = row.id,
            request = row.request,
            objective = objective,
            successCriteria = listOf("Finish the planned steps and answer the request"),
            plan = plan,
            observations = decodeObservations(row.outcomeJson),
            completedStepIndexes = decodeInts(row.completedStepsJson),
            context = decodeContext(row.contextJson),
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

    private fun encodeContext(context: List<TaskContextTurn>): String =
        runCatching { json.encodeToString(ListSerializer(TaskContextTurn.serializer()), context) }.getOrDefault("[]")

    private fun decodeContext(raw: String): List<TaskContextTurn> {
        val parsed: Result<List<TaskContextTurn>> = runCatching {
            json.decodeFromString(ListSerializer(TaskContextTurn.serializer()), raw)
        }
        return parsed.getOrDefault(emptyList())
    }
}

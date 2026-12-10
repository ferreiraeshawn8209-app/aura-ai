package com.aura.ai.agent.task

import com.aura.ai.agent.Observation
import com.aura.ai.agent.Plan
import com.aura.ai.agent.PlanStep
import com.aura.ai.data.local.entity.TaskRunStatus
import kotlinx.serialization.Serializable

/** One conversation turn kept with the task so a resumed run has the same context. */
@Serializable
data class TaskContextTurn(
    val role: String,
    val text: String,
)

/**
 * Everything needed to continue a chat task from where it stopped.
 *
 * The plan is saved once per attempt, the completed step indexes are saved after every step, and
 * the observations of those steps are kept so the resumed answer is built from real results
 * instead of being guessed again. A step that is in [completedStepIndexes] has already run and
 * must never run a second time.
 */
@Serializable
data class TaskCheckpoint(
    val taskId: Long,
    val request: String,
    val objective: String,
    val successCriteria: List<String>,
    val plan: Plan,
    val observations: List<Observation> = emptyList(),
    val completedStepIndexes: List<Int> = emptyList(),
    val context: List<TaskContextTurn> = emptyList(),
) {
    val completedSteps: Set<Int> get() = completedStepIndexes.toSet()

    val totalSteps: Int get() = plan.steps.size

    /** Steps still owed, in execution order. Completed steps are filtered out here. */
    fun remainingSteps(): List<PlanStep> =
        plan.steps.sortedBy { it.index }.filter { it.index !in completedSteps }

    fun hasWorkLeft(): Boolean = remainingSteps().isNotEmpty()

    /** Short, honest progress line for the resume card. */
    fun progressText(): String {
        val done = completedStepIndexes.distinct().count { index -> plan.steps.any { it.index == index } }
        val total = totalSteps
        val noun = if (total == 1) "step" else "steps"
        return when {
            total == 0 -> "No steps were planned."
            done == 0 -> "No $noun finished before the interruption."
            done >= total -> "All $total $noun finished; only the answer was left."
            else -> "$done of $total $noun finished."
        }
    }

    companion object {
        fun isResumable(status: TaskRunStatus): Boolean = status == TaskRunStatus.RUNNING
    }
}

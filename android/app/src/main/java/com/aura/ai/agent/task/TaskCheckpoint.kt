package com.aura.ai.agent.task

import com.aura.ai.agent.Observation
import com.aura.ai.agent.Plan
import com.aura.ai.agent.PlanStep
import kotlinx.serialization.Serializable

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
    val plan: Plan,
    val observations: List<Observation> = emptyList(),
    val completedStepIndexes: List<Int> = emptyList(),
    /**
     * The step whose work had started when the app died, if its result was never saved. Its action
     * may have run, so it is never repeated automatically; the resumed answer says so instead.
     */
    val interruptedStepIndex: Int? = null,
) {
    /** Steps still owed, in execution order. Finished and interrupted steps are filtered out. */
    fun remainingSteps(): List<PlanStep> =
        plan.steps.sortedBy { it.index }
            .filter { it.index !in completedStepIndexes && it.index != interruptedStepIndex }

    val totalSteps: Int get() = plan.steps.size

    /** Finished steps that are still part of the saved plan. */
    val completedCount: Int get() = plan.steps.count { it.index in completedStepIndexes }

    /** Short, honest progress line for the resume card. */
    fun progressText(): String {
        val done = completedCount
        val total = totalSteps
        val noun = if (total == 1) "step" else "steps"
        return when {
            total == 0 -> "No steps were planned."
            done == 0 -> "No $noun finished before the interruption."
            done >= total -> "All $total $noun finished; only the answer was left."
            else -> "$done of $total $noun finished."
        }
    }
}

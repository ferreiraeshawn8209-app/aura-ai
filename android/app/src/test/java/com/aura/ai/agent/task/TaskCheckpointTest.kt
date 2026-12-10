package com.aura.ai.agent.task

import com.aura.ai.agent.Observation
import com.aura.ai.agent.Plan
import com.aura.ai.agent.PlanStep
import com.aura.ai.data.local.entity.TaskRunStatus
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskCheckpointTest {
    private val plan = Plan(
        steps = listOf(
            PlanStep(0, "Search the web for the release notes", "search_public_web", mapOf("query" to "aura release")),
            PlanStep(1, "Open the results page", "launch_installed_app", mapOf("app_name" to "Browser")),
            PlanStep(2, "Summarise what changed", verify = "The answer names the changes"),
        ),
    )

    private fun checkpoint(
        completed: List<Int> = emptyList(),
        observations: List<Observation> = emptyList(),
    ) = TaskCheckpoint(
        taskId = 7,
        request = "Search the web for the Aura release notes and summarise them",
        objective = "Summarise the Aura release notes",
        successCriteria = listOf("The answer names the changes"),
        plan = plan,
        observations = observations,
        completedStepIndexes = completed,
        context = listOf(TaskContextTurn("user", "Search the web for the Aura release notes")),
    )

    @Test
    fun aCompletedStepIsNeverOfferedAgain() {
        val saved = checkpoint(
            completed = listOf(0),
            observations = listOf(Observation(0, true, "Three pages found")),
        )

        assertEquals(listOf(1, 2), saved.remainingSteps().map { it.index })
        assertTrue(saved.hasWorkLeft())
    }

    @Test
    fun everyFinishedStepLeavesNothingToRun() {
        val saved = checkpoint(completed = listOf(0, 1, 2))

        assertTrue(saved.remainingSteps().isEmpty())
        assertFalse(saved.hasWorkLeft())
        assertEquals("All 3 steps finished; only the answer was left.", saved.progressText())
    }

    @Test
    fun progressIsReportedAsFinishedStepsOutOfThePlan() {
        assertEquals("No steps finished before the interruption.", checkpoint().progressText())
        assertEquals("2 of 3 steps finished.", checkpoint(completed = listOf(0, 1)).progressText())
    }

    @Test
    fun stepsRunInPlanOrderEvenWhenThePlanIsSavedOutOfOrder() {
        val outOfOrder = checkpoint(
            completed = emptyList(),
        ).copy(plan = Plan(steps = listOf(plan.steps[2], plan.steps[0], plan.steps[1])))

        assertEquals(listOf(0, 1, 2), outOfOrder.remainingSteps().map { it.index })
    }

    @Test
    fun aCheckpointSurvivesBeingWrittenAndReadAsJson() {
        val saved = checkpoint(
            completed = listOf(0, 1),
            observations = listOf(
                Observation(0, true, "Three pages found"),
                Observation(1, false, "", "The browser did not open"),
            ),
        )
        val json = Json

        val encoded = json.encodeToString(TaskCheckpoint.serializer(), saved)
        val decoded = json.decodeFromString(TaskCheckpoint.serializer(), encoded)

        assertEquals(saved, decoded)
        assertEquals(listOf(2), decoded.remainingSteps().map { it.index })
    }

    @Test
    fun onlyARunningTaskIsResumable() {
        assertTrue(TaskCheckpoint.isResumable(TaskRunStatus.RUNNING))
        assertFalse(TaskCheckpoint.isResumable(TaskRunStatus.COMPLETED))
        assertFalse(TaskCheckpoint.isResumable(TaskRunStatus.FAILED))
        // A stopped or discarded task was ended on purpose and must not come back on its own.
        assertFalse(TaskCheckpoint.isResumable(TaskRunStatus.CANCELLED))
        assertFalse(TaskCheckpoint.isResumable(TaskRunStatus.DISCARDED))
    }
}

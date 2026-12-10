package com.aura.ai.agent.task

import com.aura.ai.agent.Observation
import com.aura.ai.agent.Plan
import com.aura.ai.agent.PlanStep
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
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
        plan = plan,
        observations = observations,
        completedStepIndexes = completed,
    )

    @Test
    fun aCompletedStepIsNeverOfferedAgain() {
        val saved = checkpoint(
            completed = listOf(0),
            observations = listOf(Observation(0, true, "Three pages found")),
        )

        assertEquals(listOf(1, 2), saved.remainingSteps().map { it.index })
        assertEquals(1, saved.completedCount)
    }

    @Test
    fun everyFinishedStepLeavesNothingToRun() {
        val saved = checkpoint(completed = listOf(0, 1, 2))

        assertEquals(emptyList<Int>(), saved.remainingSteps().map { it.index })
        assertEquals("All 3 steps finished; only the answer was left.", saved.progressText())
    }

    @Test
    fun progressIsReportedAsFinishedStepsOutOfThePlan() {
        assertEquals("No steps finished before the interruption.", checkpoint().progressText())
        assertEquals("2 of 3 steps finished.", checkpoint(completed = listOf(0, 1)).progressText())
    }

    @Test
    fun aStepIndexThatIsNoLongerInThePlanDoesNotCountAsProgress() {
        // A re-plan can drop a step that already ran. The card must not claim it as finished work.
        val replanned = checkpoint(completed = listOf(0, 1)).copy(
            plan = Plan(steps = listOf(PlanStep(7, "Check the battery"), PlanStep(8, "Read the price"))),
        )

        assertEquals(0, replanned.completedCount)
        assertEquals(2, replanned.remainingSteps().size)
        assertEquals("No steps finished before the interruption.", replanned.progressText())
    }

    @Test
    fun aStepThatWasRunningWhenTheAppDiedIsNotRunAgain() {
        val killedMidStep = checkpoint(completed = listOf(0)).copy(interruptedStepIndex = 1)

        assertEquals(listOf(2), killedMidStep.remainingSteps().map { it.index })
        assertEquals(1, killedMidStep.completedCount)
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

        val encoded = Json.encodeToString(TaskCheckpoint.serializer(), saved)
        val decoded = Json.decodeFromString(TaskCheckpoint.serializer(), encoded)

        assertEquals(saved, decoded)
        assertEquals(listOf(2), decoded.remainingSteps().map { it.index })
    }
}

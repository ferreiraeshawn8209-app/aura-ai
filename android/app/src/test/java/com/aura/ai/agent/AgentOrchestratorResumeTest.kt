package com.aura.ai.agent

import com.aura.ai.agent.task.TaskCheckpoint
import com.aura.ai.agent.task.TaskCheckpointStore
import com.aura.ai.agent.tool.Tool
import com.aura.ai.agent.tool.ToolRegistry
import com.aura.ai.agent.tool.ToolResult
import com.aura.ai.data.remote.CloudChatRepository
import com.aura.ai.data.remote.ProviderChatRouter
import com.aura.ai.data.remote.ollama.ChatChunk
import com.aura.ai.data.remote.ollama.OllamaError
import com.aura.ai.data.remote.ollama.OllamaRepository
import com.aura.ai.data.repository.MemoryRepository
import com.aura.ai.data.repository.ResearchKnowledgeRepository
import com.aura.ai.data.repository.SkillRepository
import com.aura.ai.data.local.entity.TaskOutcome
import com.aura.ai.data.local.entity.TaskRunStatus
import com.aura.ai.data.settings.AiProvider
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import com.aura.ai.voice.EmergencyStopController
import com.aura.ai.voice.Speaker
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * A resumed task must continue from the last saved step. The step that already ran is skipped
 * before the tool is called, so no completed action is executed twice. A run that fails while it
 * is being resumed must be closed, so it is not offered again.
 */
class AgentOrchestratorResumeTest {
    private val search = RecordingTool("search_public_web", ToolResult(true, "Second result"))
    private val openApp = RecordingTool("launch_installed_app", ToolResult(true, "Browser opened"))

    private val plan = Plan(
        steps = listOf(
            PlanStep(0, "Search the web", "search_public_web", mapOf("query" to "aura")),
            PlanStep(1, "Open the results", "launch_installed_app", mapOf("app_name" to "Browser")),
        ),
    )

    private fun checkpoint(completed: List<Int>) = TaskCheckpoint(
        taskId = 12,
        request = "Search the web for Aura and open the results",
        objective = "Find and open the Aura search results",
        plan = plan,
        observations = if (completed.isEmpty()) emptyList() else listOf(Observation(0, true, "First result")),
        completedStepIndexes = completed,
    )

    private suspend fun orchestrator(
        settings: SettingsRepository,
        store: TaskCheckpointStore,
        answer: () -> ChatChunk = { ChatChunk.Delta("The results are open.") },
    ): AgentOrchestrator {
        val ollama = mock<OllamaRepository>()
        // The router passes nulls for the optional output limits, so the stub must accept them.
        whenever(ollama.chat(any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenReturn(flowOf(answer(), ChatChunk.Done(5)))
        val memory = mock<MemoryRepository>()
        whenever(memory.recallRelevant(any(), any(), any())).thenReturn(emptyList())
        return AgentOrchestrator(
            chatRouter = ProviderChatRouter(ollama = ollama, cloud = mock<CloudChatRepository>(), settings = settings, lmStudio = mock()),
            settings = settings,
            memory = memory,
            researchKnowledge = mock<ResearchKnowledgeRepository>(),
            skills = mock<SkillRepository>(),
            registry = ToolRegistry(setOf(search, openApp)),
            learning = mock(),
            json = Json,
            emergencyStop = EmergencyStopController(settings, mock<Speaker>()),
            checkpoints = store,
        )
    }

    private fun settings(config: T1000Settings): SettingsRepository = mock<SettingsRepository>().also {
        whenever(it.settings).thenReturn(flowOf(config))
    }

    @Test
    fun resumingSkipsTheStepThatAlreadyFinished() = runTest {
        val store = RecordingStore()
        val orchestrator = orchestrator(
            settings(T1000Settings(aiProvider = AiProvider.OLLAMA, selectedModel = "qwen3:1.7b")),
            store,
        )

        val events = orchestrator.resume(checkpoint(completed = listOf(0))).toList()

        assertEquals("the finished search must not run a second time", null, search.receivedArgs)
        assertEquals(mapOf("app_name" to "Browser"), openApp.receivedArgs)
        val startedSteps = events.filterIsInstance<AgentEvent.StepStarted>().map { it.step.index }
        assertEquals(listOf(1), startedSteps)
        assertEquals(listOf(1), store.recordedSteps.keys.toList())
        assertEquals(12L, store.finishedTaskId ?: -1L)
        assertTrue("the resumed run must be closed, not left running", store.finishedStatus != null)
    }

    @Test
    fun resumingWithNoStepsLeftOnlyComposesTheAnswer() = runTest {
        val store = RecordingStore()
        val orchestrator = orchestrator(
            settings(T1000Settings(aiProvider = AiProvider.OLLAMA, selectedModel = "qwen3:1.7b")),
            store,
        )

        val events = orchestrator.resume(checkpoint(completed = listOf(0, 1))).toList()

        assertEquals(null, search.receivedArgs)
        assertEquals(null, openApp.receivedArgs)
        assertTrue(events.filterIsInstance<AgentEvent.StepStarted>().isEmpty())
        assertEquals(12L, store.finishedTaskId ?: -1L)
        assertTrue(events.filterIsInstance<AgentEvent.Answer>().single().text.isNotBlank())
    }

    @Test
    fun aLatchedStopKeepsTheTaskUnfinishedAndSaysNothingElse() = runTest {
        val store = RecordingStore()
        val orchestrator = orchestrator(
            settings(T1000Settings(selectedModel = "qwen3:1.7b", emergencyStopEngaged = true)),
            store,
        )

        val events = orchestrator.resume(checkpoint(completed = listOf(0))).toList()

        assertEquals(null, openApp.receivedArgs)
        assertTrue(events.filterIsInstance<AgentEvent.Answer>().single().text.contains("stopped", ignoreCase = true))
        // The task stays resumable: the stop is temporary, the work is not lost.
        assertEquals(null, store.finishedTaskId)
        assertEquals(null, store.retiredStatus)
    }

    @Test
    fun aStepThatWasRunningWhenTheAppDiedIsReportedAndNeverRepeated() = runTest {
        val store = RecordingStore()
        val orchestrator = orchestrator(
            settings(T1000Settings(aiProvider = AiProvider.OLLAMA, selectedModel = "qwen3:1.7b")),
            store,
        )

        val events = orchestrator.resume(
            checkpoint(completed = emptyList()).copy(interruptedStepIndex = 0),
        ).toList()

        assertEquals("the interrupted action must not run again", null, search.receivedArgs)
        assertEquals(mapOf("app_name" to "Browser"), openApp.receivedArgs)
        val reported = events.filterIsInstance<AgentEvent.StepObserved>().first().observation
        assertEquals(0, reported.stepIndex)
        assertTrue(reported.error.orEmpty().contains("not repeated"))
    }

    @Test
    fun aProviderFailureWhileResumingClosesTheRunInsteadOfLeavingItResumable() = runTest {
        val store = RecordingStore()
        val orchestrator = orchestrator(
            settings(T1000Settings(aiProvider = AiProvider.OLLAMA, selectedModel = "qwen3:1.7b")),
            store,
            answer = { ChatChunk.Error(OllamaError.Unreachable("http://pc:11434", "connection refused")) },
        )

        val events = orchestrator.resume(checkpoint(completed = listOf(0))).toList()

        assertEquals("the failed resume must not stay RUNNING", TaskRunStatus.FAILED, store.finishedStatus)
        assertTrue(events.filterIsInstance<AgentEvent.Failed>().isNotEmpty())
    }

    private class RecordingTool(
        override val name: String,
        private val result: ToolResult,
    ) : Tool {
        override val description = "Test feature"
        override val parameters = mapOf("query" to "Search terms")
        var receivedArgs: Map<String, String>? = null
            private set

        override suspend fun execute(args: Map<String, String>): ToolResult {
            receivedArgs = args
            return result
        }
    }

    private class RecordingStore : TaskCheckpointStore {
        val recordedSteps = linkedMapOf<Int, Observation>()
        var finishedTaskId: Long? = null
        var finishedStatus: TaskRunStatus? = null
        var retiredStatus: TaskRunStatus? = null

        override suspend fun start(
            request: String,
            objective: String,
            plan: Plan,
            startedAt: Long,
            now: Long,
        ): Long = 1L

        override suspend fun replacePlan(taskId: Long, plan: Plan, now: Long) = Unit

        override suspend fun recordStepStart(taskId: Long, stepIndex: Int, now: Long) = Unit

        override suspend fun recordStep(taskId: Long, stepIndex: Int, observation: Observation, now: Long) {
            recordedSteps[stepIndex] = observation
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
            finishedTaskId = taskId
            finishedStatus = status
        }

        override suspend fun retire(taskId: Long, status: TaskRunStatus, now: Long) {
            retiredStatus = status
        }

        override suspend fun findInterrupted(): TaskCheckpoint? = null
    }
}

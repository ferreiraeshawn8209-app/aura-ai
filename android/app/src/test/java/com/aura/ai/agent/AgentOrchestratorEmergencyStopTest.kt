package com.aura.ai.agent

import com.aura.ai.agent.tool.ToolRegistry
import com.aura.ai.data.remote.ProviderChatRouter
import com.aura.ai.data.repository.MemoryRepository
import com.aura.ai.data.repository.ResearchKnowledgeRepository
import com.aura.ai.data.repository.SkillRepository
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import com.aura.ai.voice.EmergencyStopController
import com.aura.ai.voice.EmergencyStopPhrase
import com.aura.ai.voice.Speaker
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class AgentOrchestratorEmergencyStopTest {
    @Test
    fun theStopPhraseLatchesBeforeAnyModelToolOrLocalRouterRuns() = runTest {
        val settings = settingsSavedAs(engaged = false)
        val events = orchestrator(settings).run("STOP KULTURE AURA").toList()

        assertEquals(
            listOf(EmergencyStopPhrase.CONFIRMATION),
            events.filterIsInstance<AgentEvent.Answer>().map { it.text },
        )
        assertTrue(events.none { it is AgentEvent.Token || it is AgentEvent.Phase })
        verify(settings).setEmergencyStopEngaged(true)
        // A typed stop must end hands-free exactly like a spoken one, or every resume
        // check starts a listener that the latch immediately refuses.
        verify(settings).setWakeWord(false)
    }

    @Test
    fun anEngagedStopAnswersEverythingWithTheStopNotice() = runTest {
        val settings = settingsSavedAs(engaged = true)
        // "what time is it" is normally answered by the local clock router; the latch
        // must win over the router and over the model.
        val events = orchestrator(settings).run("what time is it").toList()

        assertEquals(
            listOf(EmergencyStopPhrase.STOPPED_NOTICE),
            events.filterIsInstance<AgentEvent.Answer>().map { it.text },
        )
        assertTrue(events.none { it is AgentEvent.Token || it is AgentEvent.Phase })
    }

    @Test
    fun auraHasNoPathToClearItsOwnStop() = runTest {
        val settings = settingsSavedAs(engaged = false)
        orchestrator(settings).run("STOP KULTURE AURA").toList()

        verify(settings, never()).setEmergencyStopEngaged(false)
    }

    private suspend fun settingsSavedAs(engaged: Boolean): SettingsRepository {
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(flowOf(T1000Settings(emergencyStopEngaged = engaged)))
        whenever(settings.setEmergencyStopEngaged(any())).thenReturn(Unit)
        whenever(settings.setWakeWord(any())).thenReturn(Unit)
        return settings
    }

    private fun orchestrator(settings: SettingsRepository): AgentOrchestrator = AgentOrchestrator(
        chatRouter = ProviderChatRouter(ollama = mock(), cloud = mock(), settings = settings, lmStudio = mock()),
        settings = settings,
        memory = mock<MemoryRepository>(),
        researchKnowledge = mock<ResearchKnowledgeRepository>(),
        skills = mock<SkillRepository>(),
        registry = ToolRegistry(emptySet()),
        learning = mock(),
        json = Json,
        emergencyStop = EmergencyStopController(settings, mock<Speaker>()),
        checkpoints = mock<com.aura.ai.agent.task.TaskCheckpointStore>(),
    )
}

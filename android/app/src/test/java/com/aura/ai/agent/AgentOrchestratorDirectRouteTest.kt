package com.aura.ai.agent

import com.aura.ai.agent.task.TaskCheckpointStore
import com.aura.ai.agent.tool.Tool
import com.aura.ai.agent.tool.ToolRegistry
import com.aura.ai.agent.tool.ToolResult
import com.aura.ai.data.remote.CloudChatRepository
import com.aura.ai.data.remote.ProviderChatRouter
import com.aura.ai.data.remote.ollama.ChatChunk
import com.aura.ai.data.remote.ollama.OllamaChatMessage
import com.aura.ai.data.remote.ollama.OllamaRepository
import com.aura.ai.data.local.entity.MemoryEntity
import com.aura.ai.data.repository.MemoryRepository
import com.aura.ai.data.repository.ResearchKnowledgeRepository
import com.aura.ai.data.repository.SkillRepository
import com.aura.ai.data.settings.AiProvider
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import com.aura.ai.voice.EmergencyStopController
import com.aura.ai.voice.Speaker
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class AgentOrchestratorDirectRouteTest {
    @Test
    fun sensitiveMemoryTeachingIsRejectedWithoutCallingAProviderOrSavingMemory() = runTest {
        val settings = settings(T1000Settings(selectedModel = "qwen3:1.7b"))
        val memory = mock<MemoryRepository>()
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, emptySet(), ollama, cloud, memory)

        val events = orchestrator.run("Remember that my API key is sk-or-v1-1234567890abcdef").toList()

        assertTrue(events.filterIsInstance<AgentEvent.Answer>().single().text.contains("can't save"))
        verify(memory, never()).remember(any(), any(), any(), any(), any(), anyOrNull())
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitHandsFreeCommandsRunWithoutASelectedModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val handsFree = RecordingTool("set_hands_free_mode", ToolResult(true, "Hands-free start requested."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(handsFree), ollama, cloud)

        val events = orchestrator.run("Switch your hands-free mode on").toList()

        assertEquals(mapOf("enabled" to "true"), handsFree.receivedArgs)
        assertEquals("Hands-free start requested.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitWhatsAppLaunchRunsWithoutASelectedModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val openWhatsApp = RecordingTool("open_whatsapp", ToolResult(true, "WhatsApp launch requested."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(openWhatsApp), ollama, cloud)

        val events = orchestrator.run("Please open WhatsApp").toList()

        assertEquals(emptyMap<String, String>(), openWhatsApp.receivedArgs)
        assertEquals("WhatsApp launch requested.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        assertTrue(events.filterIsInstance<AgentEvent.StepObserved>().single().observation.success)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitPhoneHardwareCommandsRunWithoutASelectedModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val hardware = RecordingTool("control_phone_hardware", ToolResult(true, "Phone flashlight is on."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(hardware), ollama, cloud)

        val events = orchestrator.run("Yo yo yo, turn on the flashlight").toList()

        assertEquals(mapOf("action" to "flashlight_on"), hardware.receivedArgs)
        assertEquals("Phone flashlight is on.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        assertTrue(events.filterIsInstance<AgentEvent.Verified>().single().verdict.verified)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitMediaVolumeReadRunsWithoutASelectedModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val hardware = RecordingTool("control_phone_hardware", ToolResult(true, "Phone media volume is 35%."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(hardware), ollama, cloud)

        val events = orchestrator.run("What's my media volume?").toList()

        assertEquals(mapOf("action" to "get_media_volume"), hardware.receivedArgs)
        assertEquals("Phone media volume is 35%.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitPhoneBatteryRequestRunsWithoutASelectedModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val deviceStatus = RecordingTool("device_status", ToolResult(true, "Phone battery is at 64%."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(deviceStatus), ollama, cloud)

        val events = orchestrator.runVoice("Yo yo yo, what's my battery level?").toList()

        assertEquals(mapOf("require_battery" to "true"), deviceStatus.receivedArgs)
        assertTrue(events.none { it is AgentEvent.Acknowledgement })
        assertEquals("Phone battery is at 64%.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun voiceClockQuestionAnswersWithoutStartingACloudOrLocalModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null, cloudModel = ""))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, emptySet(), ollama, cloud)

        val events = orchestrator.runVoice("what time is it").toList()

        val answer = events.filterIsInstance<AgentEvent.Answer>().single().text
        assertTrue(answer.startsWith("It's "))
        assertTrue(answer.endsWith('.'))
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun voiceArithmeticQuestionAnswersWithoutStartingACloudOrLocalModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null, cloudModel = ""))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, emptySet(), ollama, cloud)

        val events = orchestrator.runVoice("what's five plus five").toList()

        assertEquals("10", events.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun ordinaryVoiceConversationUsesShortLocalAttemptWhenCloudBackupIsConfigured() = runTest {
        val settings = settings(
            T1000Settings(
                aiProvider = AiProvider.OLLAMA,
                selectedModel = "qwen3:1.7b",
                cloudModel = "openrouter/example",
                requestTimeoutSeconds = 120,
            ),
        ).also { whenever(it.hasCloudApiKey()).thenReturn(true) }
        val ollama = mock<OllamaRepository>()
        val memory = mock<MemoryRepository>()
        val savedPreference = MemoryEntity(type = "PREFERENCE", content = "The user prefers concise spoken replies.")
        whenever(
            ollama.chat(
                model = eq("qwen3:1.7b"),
                messages = any(),
                temperature = any(),
                timeoutSeconds = eq(30),
                numCtx = eq(2048),
                numPredict = eq(80),
                hostedCloud = eq(false),
            ),
        ).thenReturn(flowOf(ChatChunk.Delta("I'm doing well."), ChatChunk.Done(4)))
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, emptySet(), ollama, cloud, memory = memory)
        // Set after the helper's default, so this test's saved preference is what recall returns.
        whenever(memory.recallRelevant(any(), any(), any())).thenReturn(listOf(savedPreference))

        val events = orchestrator.runVoice("How's your day going?").toList()

        assertEquals("I'm doing well.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        val capturedMessages = argumentCaptor<List<OllamaChatMessage>>()
        verify(ollama, times(1)).chat(
            model = eq("qwen3:1.7b"),
            messages = capturedMessages.capture(),
            temperature = any(),
            timeoutSeconds = eq(30),
            numCtx = eq(2048),
            numPredict = eq(80),
            hostedCloud = eq(false),
        )
        assertTrue(capturedMessages.firstValue.first().content.contains(savedPreference.content))
        verify(memory, times(1)).recallRelevant(eq("How's your day going?"), eq(AgentPrompts.MAX_VOICE_MEMORIES), any())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitWebSearchRunsWithoutASelectedModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val webSearch = RecordingTool("search_public_web", ToolResult(true, "Found two useful pages."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(webSearch), ollama, cloud)

        val events = orchestrator.run("Search the web for Aura voice control").toList()

        assertTrue(events.filterIsInstance<AgentEvent.StepObserved>().single().observation.success)
        assertEquals("Found two useful pages.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        val answerIndex = events.indexOfFirst { it is AgentEvent.Answer }
        val learningIndex = events.indexOfFirst { it is AgentEvent.Phase && it.phase == AgentPhase.LEARN }
        assertTrue("A verified feature answer should be emitted before learning is recorded", answerIndex in 0 until learningIndex)
        assertTrue(webSearch.receivedArgs == mapOf("query" to "Aura voice control"))
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun politeVoiceStyleWebSearchRunsThroughTheDirectRoute() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val webSearch = RecordingTool("search_public_web", ToolResult(true, "Found two useful pages."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(webSearch), ollama, cloud)

        val events = orchestrator.runVoice("Can you please search the web for Aura voice control?").collectWithSpokenAcknowledgement()

        assertEquals(listOf("I'll be back"), events.filterIsInstance<AgentEvent.Acknowledgement>().map { it.text })
        assertEquals(mapOf("query" to "Aura voice control"), webSearch.receivedArgs)
        assertEquals("Found two useful pages.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        assertTrue(events.filterIsInstance<AgentEvent.StepObserved>().single().observation.success)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitDemoTradeRunsWithoutASelectedModelAndKeepsTheExactArguments() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val trade = RecordingTool("place_demo_trade", ToolResult(true, "Demo order 42 filled."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(trade), ollama, cloud)

        val events = orchestrator.run("Please buy 0.001 btcusdt in demo").toList()

        assertEquals(
            mapOf("symbol" to "BTCUSDT", "side" to "BUY", "quantity" to "0.001"),
            trade.receivedArgs,
        )
        assertEquals("Demo order 42 filled.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        assertTrue(events.filterIsInstance<AgentEvent.Verified>().single().verdict.verified)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitRelativeReminderRunsWithoutASelectedModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val reminder = RecordingTool("set_timer", ToolResult(true, "Reminder queued."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(reminder), ollama, cloud)

        val events = orchestrator.run("Remind me in 10 minutes to call Shawn").toList()

        assertEquals(mapOf("title" to "call Shawn", "seconds" to "600"), reminder.receivedArgs)
        assertEquals("Reminder queued.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitInternalScreenCommandNavigatesWithoutAModelOrAutonomy() = runTest {
        val settings = settings(T1000Settings(selectedModel = null, autonomyEnabled = false))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, emptySet(), ollama, cloud)

        val events = orchestrator.run("Open T1000 Settings").toList()

        assertEquals(AgentScreen.SETTINGS, events.filterIsInstance<AgentEvent.NavigateToScreen>().single().screen)
        assertEquals("Opening Settings.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitWazeDirectionsRunWithoutASelectedModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val navigation = RecordingTool("start_gps_navigation", ToolResult(true, "Opened Waze directions to N1 City Mall."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(navigation), ollama, cloud)

        val events = orchestrator.run("Navigate to N1 City Mall").toList()

        assertEquals(mapOf("destination" to "N1 City Mall", "mode" to "driving"), navigation.receivedArgs)
        assertEquals("Opened Waze directions to N1 City Mall.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitSavedContactCallUsesTheDirectToolRouteWithoutAModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val call = RecordingTool("call_saved_contact", ToolResult(true, "Android started the requested call."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(call), ollama, cloud)

        val events = orchestrator.run("Call John Smith on his mobile").toList()

        assertEquals(
            mapOf("contact_name" to "John Smith", "phone_type" to "mobile", "phone_ending" to ""),
            call.receivedArgs,
        )
        assertEquals("Android started the requested call.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitSavedContactTextUsesTheDirectToolRouteWithoutAModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val text = RecordingTool("text_saved_contact", ToolResult(true, "Android accepted the SMS."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(text), ollama, cloud)

        val events = orchestrator.run("Text John Smith saying I'm running late").toList()

        assertEquals(
            mapOf(
                "contact_name" to "John Smith",
                "phone_type" to "",
                "phone_ending" to "",
                "message" to "I'm running late",
            ),
            text.receivedArgs,
        )
        assertEquals("Android accepted the SMS.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitPhoneNumberCallAndTextUseDirectRoutesWithoutAModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val call = RecordingTool("start_phone_call", ToolResult(true, "Call started."))
        val text = RecordingTool("send_text_message", ToolResult(true, "SMS submitted."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(call, text), ollama, cloud)

        val callEvents = orchestrator.run("Call +1 202 555 0184").toList()
        val textEvents = orchestrator.run("Text +1 202 555 0184 saying I'm running late").toList()

        assertEquals(mapOf("phone_number" to "+1 202 555 0184"), call.receivedArgs)
        assertEquals(
            mapOf("phone_number" to "+1 202 555 0184", "message" to "I'm running late"),
            text.receivedArgs,
        )
        assertEquals("Call started.", callEvents.filterIsInstance<AgentEvent.Answer>().single().text)
        assertEquals("SMS submitted.", textEvents.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitPhoneSecurityScanRunsWithoutASelectedModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val scan = RecordingTool("scan_installed_apps_for_risk_signals", ToolResult(true, "Reviewed apps locally. No review flags were found."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(scan), ollama, cloud)

        val events = orchestrator.run("Scan my phone for malware and spyware").toList()

        assertEquals(emptyMap<String, String>(), scan.receivedArgs)
        assertEquals("Reviewed apps locally. No review flags were found.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitGitHubComparisonRunsWithoutASelectedModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val compare = RecordingTool("github_compare_refs", ToolResult(true, "GitHub comparison: main...feature/voice (ahead; 1 commit)."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(compare), ollama, cloud)

        val events = orchestrator.run("Compare branch main to branch feature/voice").toList()

        assertEquals(mapOf("base" to "main", "head" to "feature/voice"), compare.receivedArgs)
        assertEquals("GitHub comparison: main...feature/voice (ahead; 1 commit).", events.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitGitHubBuildAndDeployRunsWithoutASelectedModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val workflow = RecordingTool("github_run_project_workflow", ToolResult(true, "GitHub queued build,deploy workflow run 42."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(workflow), ollama, cloud)

        val events = orchestrator.run("Build and deploy my GitHub project on branch release/1.2").toList()

        assertEquals(mapOf("intent" to "build,deploy", "branch" to "release/1.2"), workflow.receivedArgs)
        assertEquals("GitHub queued build,deploy workflow run 42.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitGitHubMergeUsesExactPullNumberWithoutASelectedModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null, githubBusinessRepository = "aura/business-app"))
        val merge = RecordingTool("github_merge_pull_request", ToolResult(true, "Pull request #27 merged with a squash commit."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(merge), ollama, cloud)

        val events = orchestrator.run("Merge PR #27").toList()

        assertEquals(mapOf("pull_number" to "27"), merge.receivedArgs)
        assertEquals("Pull request #27 merged with a squash commit.", events.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitMusicOrganizationAndDuplicateScanRunWithoutASelectedModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val music = RecordingTool("manage_music_library", ToolResult(true, "Music action completed."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(music), ollama, cloud)

        val sortEvents = orchestrator.run("Sort my songs by genre").toList()

        assertEquals(mapOf("action" to "organize_by_genre"), music.receivedArgs)
        assertEquals("Music action completed.", sortEvents.filterIsInstance<AgentEvent.Answer>().single().text)

        val duplicateEvents = orchestrator.run("Scan my music for duplicate songs").toList()

        assertEquals(mapOf("action" to "scan_duplicates"), music.receivedArgs)
        assertEquals("Music action completed.", duplicateEvents.filterIsInstance<AgentEvent.Answer>().single().text)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun explicitMusicDuplicateRemovalUsesTheRemovalActionWithoutAModel() = runTest {
        val settings = settings(T1000Settings(selectedModel = null))
        val music = RecordingTool("manage_music_library", ToolResult(true, "Removed 2 duplicate files."))
        val orchestrator = orchestrator(settings, setOf(music), mock(), mock())

        val events = orchestrator.run("Remove duplicate songs from my music").toList()

        assertEquals("Agent events: $events", mapOf("action" to "remove_duplicates"), music.receivedArgs)
        assertEquals("Removed 2 duplicate files.", events.filterIsInstance<AgentEvent.Answer>().single().text)
    }

    @Test
    fun findingMusicDoesNotAccidentallyStartDuplicateScan() = runTest {
        val settings = settings(T1000Settings(aiProvider = AiProvider.OLLAMA, selectedModel = "qwen3:1.7b"))
        val music = RecordingTool("manage_music_library", ToolResult(true, "Duplicate scan completed."))
        val ollama = mock<OllamaRepository>()
        whenever(ollama.chat(any(), any(), any(), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenReturn(flowOf(ChatChunk.Delta("Here are a few tracks to consider."), ChatChunk.Done(1)))
        val memory = mock<MemoryRepository>()
        whenever(memory.getRelevantMemories(8)).thenReturn(flowOf(emptyList()))
        val research = mock<ResearchKnowledgeRepository>()
        whenever(research.contextFor("Find music for my gym playlist")).thenReturn(emptyList())
        val orchestrator = orchestrator(settings, setOf(music), ollama, mock(), memory, research)

        val events = orchestrator.run("Find music for my gym playlist").toList()

        assertEquals(null, music.receivedArgs)
        assertTrue(events.none { it is AgentEvent.StepStarted })
    }

    @Test
    fun explicitFeatureFailureIsReturnedWithoutASecondModelCall() = runTest {
        val settings = settings(T1000Settings(selectedModel = "qwen3:4b"))
        val webSearch = RecordingTool("search_public_web", ToolResult(false, "", "The public search service timed out."))
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val orchestrator = orchestrator(settings, setOf(webSearch), ollama, cloud)

        val events = orchestrator.run("Search the web for Aura voice control").toList()

        val observation = events.filterIsInstance<AgentEvent.StepObserved>().single().observation
        assertFalse(observation.success)
        assertEquals(
            "I couldn't complete 'Search the public web for the requested information': The public search service timed out.",
            events.filterIsInstance<AgentEvent.Answer>().single().text,
        )
        assertEquals(
            "The public search service timed out.",
            events.filterIsInstance<AgentEvent.Failed>().single().message,
        )
        val answerIndex = events.indexOfFirst { it is AgentEvent.Answer }
        val failureIndex = events.indexOfFirst { it is AgentEvent.Failed }
        val learningIndex = events.indexOfFirst { it is AgentEvent.Phase && it.phase == AgentPhase.LEARN }
        assertTrue("The failed-action response should be emitted before learning is recorded", answerIndex in 0 until learningIndex)
        assertTrue("The failure reason should be emitted before learning is recorded", failureIndex in 0 until learningIndex)
        verify(ollama, never()).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun failedBuildSkipsTheDependentGitHubPublishStep() = runTest {
        val settings = settings(T1000Settings(selectedModel = null, githubBusinessRepository = "owner/repo"))
        val build = RecordingTool("build_web_app", ToolResult(false, "", "The app builder failed."))
        val publish = RecordingTool("github_publish_built_web_app", ToolResult(true, "Pull request opened."))
        val orchestrator = orchestrator(settings, setOf(build, publish), mock(), mock())

        val events = orchestrator.run("Build a tracker app and publish it to GitHub").toList()

        assertEquals(null, publish.receivedArgs)
        val observations = events.filterIsInstance<AgentEvent.StepObserved>().map { it.observation }
        assertEquals(2, observations.size)
        assertFalse(observations[0].success)
        assertFalse(observations[1].success)
        assertTrue(observations[1].error.orEmpty().contains("earlier step failed"))
    }

    @Test
    fun toolCancellationPropagatesAndDoesNotRunDependentPublish() = runTest {
        val settings = settings(T1000Settings(selectedModel = null, githubBusinessRepository = "owner/repo"))
        var buildStarted = false
        val build = object : Tool {
            override val name = "build_web_app"
            override val description = "Build an app"
            override val parameters = mapOf("request" to "App request")

            override suspend fun execute(args: Map<String, String>): ToolResult {
                buildStarted = true
                throw CancellationException("Stopped by the user")
            }
        }
        val publish = RecordingTool("github_publish_built_web_app", ToolResult(true, "Pull request opened."))
        val orchestrator = orchestrator(settings, setOf(build, publish), mock(), mock())

        var cancellationPropagated = false
        try {
            orchestrator.run("Build a tracker app and publish it to GitHub").toList()
        } catch (_: CancellationException) {
            cancellationPropagated = true
        }

        assertTrue(buildStarted)
        assertTrue(cancellationPropagated)
        assertEquals(null, publish.receivedArgs)
    }

    private suspend fun orchestrator(
        settings: SettingsRepository,
        tools: Set<Tool>,
        ollama: OllamaRepository,
        cloud: CloudChatRepository,
        memory: MemoryRepository = mock(),
        researchKnowledge: ResearchKnowledgeRepository = mock(),
    ): AgentOrchestrator {
        // Recall is relevance-ranked against a real database; a mock must return an empty list
        // rather than null, because the prompt takes a non-null list of saved memories.
        whenever(memory.recallRelevant(any(), any(), any())).thenReturn(emptyList())
        return AgentOrchestrator(
        chatRouter = ProviderChatRouter(ollama = ollama, cloud = cloud, settings = settings, lmStudio = mock()),
        settings = settings,
        memory = memory,
        researchKnowledge = researchKnowledge,
        skills = mock<SkillRepository>(),
        registry = ToolRegistry(tools),
        learning = mock<LearningEngine>(),
        json = Json,
        emergencyStop = EmergencyStopController(settings, mock<Speaker>()),
        checkpoints = mock<TaskCheckpointStore>(),
        )
    }

    private fun settings(config: T1000Settings): SettingsRepository = mock<SettingsRepository>().also {
        whenever(it.settings).thenReturn(flowOf(config))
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

    private suspend fun Flow<AgentEvent>.collectWithSpokenAcknowledgement(): List<AgentEvent> {
        val events = mutableListOf<AgentEvent>()
        collect { event ->
            events += event
            if (event is AgentEvent.Acknowledgement) event.spoken.complete(true)
        }
        return events
    }
}

package com.aura.ai.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModelStore
import com.aura.ai.agent.tool.WindowsDesktopAgentClient
import com.aura.ai.agent.tool.LocalOllamaHelperStartResult
import com.aura.ai.coding.data.repository.GitHubCodingRepository
import com.aura.ai.data.local.dao.MessageDao
import com.aura.ai.data.local.dao.TaskHistoryDao
import com.aura.ai.data.remote.CloudChatRepository
import com.aura.ai.data.remote.ollama.OllamaModel
import com.aura.ai.data.remote.ollama.OllamaRepository
import com.aura.ai.data.remote.ollama.OllamaResult
import com.aura.ai.data.settings.AiProvider
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import com.aura.ai.voice.ElevenLabsSpeechService
import com.aura.ai.voice.Speaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsCoreIntegrationTest {
    @Test
    fun successfulPcPairingSavesCredentialsAndChecksOllamaAtThePairedAddress() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val previousUrl = "http://192.168.8.18:11435"
            val pairedUrl = "http://192.168.8.23:11435"
            val pairedHost = "192.168.8.23"
            val pairingToken = "0123456789abcdef0123456789abcdef"
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(
                    T1000Settings(
                        aiProvider = AiProvider.OPENAI_COMPATIBLE,
                        ollamaBaseUrl = previousUrl,
                        ollamaLastLanBaseUrl = previousUrl,
                        selectedModel = null,
                    ),
                ),
            )
            whenever(settings.speechVoiceGenderOverrides).thenReturn(flowOf(emptyMap()))

            val ollama = mock<OllamaRepository>()
            whenever(ollama.testConnection(pairedUrl)).thenReturn(OllamaResult.Success("0.1.0"))
            val models = listOf(OllamaModel("qwen3:1.7b"))
            whenever(ollama.listModels(pairedUrl)).thenReturn(OllamaResult.Success(models))
            val windowsAgent = mock<WindowsDesktopAgentClient>()
            whenever(windowsAgent.testConnection(pairedHost, 3002, pairingToken))
                .thenReturn(Result.success("Connected to Aura on this PC."))

            val speaker = mock<Speaker>()
            whenever(speaker.availableVoices).thenReturn(MutableStateFlow(emptyList()))
            whenever(speaker.error).thenReturn(MutableStateFlow(null))
            val context = mock<Context>()
            whenever(context.packageName).thenReturn("com.aura.ai.debug")
            val messages = mock<MessageDao>()
            whenever(messages.observeCount()).thenReturn(flowOf(0))
            val taskHistory = mock<TaskHistoryDao>()
            whenever(taskHistory.observeCount()).thenReturn(flowOf(0))

            val viewModel = SettingsViewModel(
                settings = settings,
                ollama = ollama,
                cloud = mock<CloudChatRepository>(),
                github = mock<GitHubCodingRepository>(),
                windowsAgent = windowsAgent,
                messages = messages,
                taskHistory = taskHistory,
                speaker = speaker,
                elevenLabsSpeech = mock<ElevenLabsSpeechService>(),
                context = context,
            )
            store.put("settings", viewModel)
            advanceUntilIdle()

            viewModel.onWindowsAgentHostChange(pairedHost)
            viewModel.onWindowsAgentTokenChange(pairingToken)
            viewModel.testWindowsAgentConnection()
            advanceUntilIdle()

            verify(windowsAgent).testConnection(pairedHost, 3002, pairingToken)
            verify(settings).setWindowsAgentConnection(pairedHost, 3002)
            verify(settings).saveWindowsAgentToken(pairingToken)
            verify(settings).setBaseUrl(pairedUrl)
            verify(ollama).testConnection(pairedUrl)
            verify(ollama).listModels(pairedUrl)
            assertEquals(pairedUrl, viewModel.conn.value.urlDraft)
            assertEquals(true, viewModel.conn.value.connected)
            assertEquals(models, viewModel.conn.value.models)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun manuallyStartingPairedPcOllamaUsesReturnedAddressAndKeepsCloudProviderSelected() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val pcHost = "192.168.8.23"
            val pcPort = 3005
            val pairingToken = "0123456789abcdef0123456789abcdef"
            val helperUrl = "http://192.168.8.23:11435"
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(
                    T1000Settings(
                        aiProvider = AiProvider.OPENAI_COMPATIBLE,
                        ollamaBaseUrl = "http://192.168.8.18:11435",
                        ollamaLastLanBaseUrl = "http://192.168.8.18:11435",
                        selectedModel = null,
                        windowsAgentHost = pcHost,
                        windowsAgentPort = pcPort,
                    ),
                ),
            )
            whenever(settings.speechVoiceGenderOverrides).thenReturn(flowOf(emptyMap()))
            whenever(settings.hasWindowsAgentToken()).thenReturn(true)
            whenever(settings.windowsAgentToken()).thenReturn(pairingToken)

            val ollama = mock<OllamaRepository>()
            whenever(ollama.testConnection(helperUrl)).thenReturn(OllamaResult.Success("0.1.0"))
            val models = listOf(OllamaModel("qwen3:1.7b"))
            whenever(ollama.listModels(helperUrl)).thenReturn(OllamaResult.Success(models))
            val windowsAgent = mock<WindowsDesktopAgentClient>()
            whenever(windowsAgent.startLocalOllamaHelper(pcHost, pcPort, pairingToken)).thenReturn(
                Result.success(LocalOllamaHelperStartResult(helperUrl, alreadyRunning = false, ready = true)),
            )

            val speaker = mock<Speaker>()
            whenever(speaker.availableVoices).thenReturn(MutableStateFlow(emptyList()))
            whenever(speaker.error).thenReturn(MutableStateFlow(null))
            val context = mock<Context>()
            whenever(context.packageName).thenReturn("com.aura.ai.debug")
            val messages = mock<MessageDao>()
            whenever(messages.observeCount()).thenReturn(flowOf(0))
            val taskHistory = mock<TaskHistoryDao>()
            whenever(taskHistory.observeCount()).thenReturn(flowOf(0))

            val viewModel = SettingsViewModel(
                settings = settings,
                ollama = ollama,
                cloud = mock<CloudChatRepository>(),
                github = mock<GitHubCodingRepository>(),
                windowsAgent = windowsAgent,
                messages = messages,
                taskHistory = taskHistory,
                speaker = speaker,
                elevenLabsSpeech = mock<ElevenLabsSpeechService>(),
                context = context,
            )
            store.put("settings", viewModel)
            advanceUntilIdle()

            viewModel.startLocalOllamaOnPairedPc()
            advanceUntilIdle()

            verify(windowsAgent).startLocalOllamaHelper(pcHost, pcPort, pairingToken)
            verify(settings).rememberOllamaLanBaseUrl(helperUrl)
            verify(ollama).testConnection(helperUrl)
            verify(ollama).listModels(helperUrl)
            verify(settings, never()).useOllama()
            assertEquals(helperUrl, viewModel.conn.value.urlDraft)
            assertEquals(true, viewModel.conn.value.connected)
            assertEquals(models, viewModel.conn.value.models)
            assertTrue(viewModel.conn.value.windowsAgentMessage.orEmpty().contains("Started the local Ollama helper"))
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun manualHelperStartClearsSpinnerAndKeepsAddressWhenSettingsStorageFails() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val pcHost = "192.168.8.23"
            val pcPort = 3005
            val pairingToken = "0123456789abcdef0123456789abcdef"
            val helperUrl = "http://192.168.8.23:11435"
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(
                    T1000Settings(
                        aiProvider = AiProvider.OPENAI_COMPATIBLE,
                        ollamaBaseUrl = "http://192.168.8.18:11435",
                        ollamaLastLanBaseUrl = "http://192.168.8.18:11435",
                        selectedModel = null,
                        windowsAgentHost = pcHost,
                        windowsAgentPort = pcPort,
                    ),
                ),
            )
            whenever(settings.speechVoiceGenderOverrides).thenReturn(flowOf(emptyMap()))
            whenever(settings.hasWindowsAgentToken()).thenReturn(true)
            whenever(settings.windowsAgentToken()).thenReturn(pairingToken)
            whenever(settings.rememberOllamaLanBaseUrl(helperUrl)).thenThrow(IllegalStateException("DataStore unavailable"))

            val windowsAgent = mock<WindowsDesktopAgentClient>()
            whenever(windowsAgent.startLocalOllamaHelper(pcHost, pcPort, pairingToken)).thenReturn(
                Result.success(LocalOllamaHelperStartResult(helperUrl, alreadyRunning = false, ready = true)),
            )
            val speaker = mock<Speaker>()
            whenever(speaker.availableVoices).thenReturn(MutableStateFlow(emptyList()))
            whenever(speaker.error).thenReturn(MutableStateFlow(null))
            val context = mock<Context>()
            whenever(context.packageName).thenReturn("com.aura.ai.debug")
            val messages = mock<MessageDao>()
            whenever(messages.observeCount()).thenReturn(flowOf(0))
            val taskHistory = mock<TaskHistoryDao>()
            whenever(taskHistory.observeCount()).thenReturn(flowOf(0))
            val ollama = mock<OllamaRepository>()

            val viewModel = SettingsViewModel(
                settings = settings,
                ollama = ollama,
                cloud = mock<CloudChatRepository>(),
                github = mock<GitHubCodingRepository>(),
                windowsAgent = windowsAgent,
                messages = messages,
                taskHistory = taskHistory,
                speaker = speaker,
                elevenLabsSpeech = mock<ElevenLabsSpeechService>(),
                context = context,
            )
            store.put("settings", viewModel)
            advanceUntilIdle()

            viewModel.startLocalOllamaOnPairedPc()
            advanceUntilIdle()

            assertEquals(false, viewModel.conn.value.startingLocalOllama)
            assertEquals(helperUrl, viewModel.conn.value.urlDraft)
            assertTrue(viewModel.conn.value.message.orEmpty().contains("Tap Connect & test"))
            assertTrue(viewModel.conn.value.windowsAgentMessage.orEmpty().contains("DataStore unavailable"))
            verify(settings, never()).setBaseUrl(helperUrl)
            verify(ollama, never()).testConnection(helperUrl)
            verify(settings, never()).useOllama()
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun failedPcPairingDoesNotSaveCredentialsOrChangeTheOllamaAddress() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val previousUrl = "http://192.168.8.18:11435"
            val pairedHost = "192.168.8.23"
            val pairingToken = "0123456789abcdef0123456789abcdef"
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(
                    T1000Settings(
                        aiProvider = AiProvider.OPENAI_COMPATIBLE,
                        ollamaBaseUrl = previousUrl,
                        ollamaLastLanBaseUrl = previousUrl,
                        selectedModel = null,
                    ),
                ),
            )
            whenever(settings.speechVoiceGenderOverrides).thenReturn(flowOf(emptyMap()))

            val windowsAgent = mock<WindowsDesktopAgentClient>()
            whenever(windowsAgent.testConnection(pairedHost, 3002, pairingToken))
                .thenReturn(Result.failure(IllegalStateException("The PC rejected this pairing code.")))
            val speaker = mock<Speaker>()
            whenever(speaker.availableVoices).thenReturn(MutableStateFlow(emptyList()))
            whenever(speaker.error).thenReturn(MutableStateFlow(null))
            val context = mock<Context>()
            whenever(context.packageName).thenReturn("com.aura.ai.debug")
            val messages = mock<MessageDao>()
            whenever(messages.observeCount()).thenReturn(flowOf(0))
            val taskHistory = mock<TaskHistoryDao>()
            whenever(taskHistory.observeCount()).thenReturn(flowOf(0))

            val viewModel = SettingsViewModel(
                settings = settings,
                ollama = mock<OllamaRepository>(),
                cloud = mock<CloudChatRepository>(),
                github = mock<GitHubCodingRepository>(),
                windowsAgent = windowsAgent,
                messages = messages,
                taskHistory = taskHistory,
                speaker = speaker,
                elevenLabsSpeech = mock<ElevenLabsSpeechService>(),
                context = context,
            )
            store.put("settings", viewModel)
            advanceUntilIdle()

            viewModel.onWindowsAgentHostChange(pairedHost)
            viewModel.onWindowsAgentTokenChange(pairingToken)
            viewModel.testWindowsAgentConnection()
            advanceUntilIdle()

            verify(settings, never()).setWindowsAgentConnection(pairedHost, 3002)
            verify(settings, never()).saveWindowsAgentToken(pairingToken)
            verify(settings, never()).setBaseUrl("http://$pairedHost:11435")
            assertEquals(previousUrl, viewModel.conn.value.urlDraft)
            assertEquals("The PC rejected this pairing code.", viewModel.conn.value.windowsAgentMessage)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun connectionTestFindsModelsOnAuraPortWhenStandardPortHasNoModels() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val primaryUrl = "http://192.168.8.16:11434"
            val auraUrl = "http://192.168.8.16:11435"
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(
                    T1000Settings(
                        aiProvider = AiProvider.OPENAI_COMPATIBLE,
                        ollamaBaseUrl = primaryUrl,
                        ollamaLastLanBaseUrl = primaryUrl,
                        selectedModel = null,
                    ),
                ),
            )
            whenever(settings.speechVoiceGenderOverrides).thenReturn(flowOf(emptyMap()))

            val ollama = mock<OllamaRepository>()
            whenever(ollama.testConnection(primaryUrl)).thenReturn(OllamaResult.Success("0.1.0"))
            whenever(ollama.listModels(primaryUrl)).thenReturn(OllamaResult.Success(emptyList()))
            val models = listOf(OllamaModel("qwen3:1.7b"), OllamaModel("qwen3:4b-q4_K_M"))
            whenever(ollama.testConnection(auraUrl)).thenReturn(OllamaResult.Success("0.1.0"))
            whenever(ollama.listModels(auraUrl)).thenReturn(OllamaResult.Success(models))

            val speaker = mock<Speaker>()
            whenever(speaker.availableVoices).thenReturn(MutableStateFlow(emptyList()))
            whenever(speaker.error).thenReturn(MutableStateFlow(null))
            val context = mock<Context>()
            whenever(context.packageName).thenReturn("com.aura.ai.debug")
            val messages = mock<MessageDao>()
            whenever(messages.observeCount()).thenReturn(flowOf(0))
            val taskHistory = mock<TaskHistoryDao>()
            whenever(taskHistory.observeCount()).thenReturn(flowOf(0))

            val viewModel = SettingsViewModel(
                settings = settings,
                ollama = ollama,
                cloud = mock<CloudChatRepository>(),
                github = mock<GitHubCodingRepository>(),
                windowsAgent = mock<WindowsDesktopAgentClient>(),
                messages = messages,
                taskHistory = taskHistory,
                speaker = speaker,
                elevenLabsSpeech = mock<ElevenLabsSpeechService>(),
                context = context,
            )
            store.put("settings", viewModel)
            advanceUntilIdle()

            viewModel.onUrlDraftChange(primaryUrl)
            viewModel.saveUrlAndTest()
            advanceUntilIdle()

            assertEquals(true, viewModel.conn.value.connected)
            assertEquals(auraUrl, viewModel.conn.value.urlDraft)
            assertEquals(models, viewModel.conn.value.models)
            verify(settings).setBaseUrl(auraUrl)
            verify(settings).setModel("qwen3:1.7b")
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun failedDefaultPortUsesReachableAlternateServerEvenWhenItHasNoModels() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val auraUrl = "http://192.168.8.18:11435"
            val standardUrl = "http://192.168.8.18:11434"
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(
                    T1000Settings(
                        aiProvider = AiProvider.OPENAI_COMPATIBLE,
                        ollamaBaseUrl = auraUrl,
                        ollamaLastLanBaseUrl = auraUrl,
                        selectedModel = null,
                    ),
                ),
            )
            whenever(settings.speechVoiceGenderOverrides).thenReturn(flowOf(emptyMap()))

            val ollama = mock<OllamaRepository>()
            whenever(ollama.testConnection(auraUrl)).thenReturn(
                OllamaResult.Failure(com.aura.ai.data.remote.ollama.OllamaError.Unreachable(auraUrl, "connection refused")),
            )
            whenever(ollama.listModels(standardUrl)).thenReturn(OllamaResult.Success(emptyList()))

            val speaker = mock<Speaker>()
            whenever(speaker.availableVoices).thenReturn(MutableStateFlow(emptyList()))
            whenever(speaker.error).thenReturn(MutableStateFlow(null))
            val context = mock<Context>()
            whenever(context.packageName).thenReturn("com.aura.ai.debug")
            val messages = mock<MessageDao>()
            whenever(messages.observeCount()).thenReturn(flowOf(0))
            val taskHistory = mock<TaskHistoryDao>()
            whenever(taskHistory.observeCount()).thenReturn(flowOf(0))

            val viewModel = SettingsViewModel(
                settings = settings,
                ollama = ollama,
                cloud = mock<CloudChatRepository>(),
                github = mock<GitHubCodingRepository>(),
                windowsAgent = mock<WindowsDesktopAgentClient>(),
                messages = messages,
                taskHistory = taskHistory,
                speaker = speaker,
                elevenLabsSpeech = mock<ElevenLabsSpeechService>(),
                context = context,
            )
            store.put("settings", viewModel)
            advanceUntilIdle()

            viewModel.onUrlDraftChange(auraUrl)
            viewModel.saveUrlAndTest()
            advanceUntilIdle()

            assertEquals(true, viewModel.conn.value.connected)
            assertEquals(standardUrl, viewModel.conn.value.urlDraft)
            assertTrue(viewModel.conn.value.models.isEmpty())
            assertTrue(viewModel.conn.value.message.orEmpty().contains("alternate local port"))
            assertTrue(viewModel.conn.value.message.orEmpty().contains("%USERPROFILE%\\.ollama\\models"))
            assertTrue(viewModel.conn.value.message.orEmpty().contains("do not start a second server"))
            verify(settings).setBaseUrl(standardUrl)
            verify(ollama, never()).testConnection(standardUrl)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun selectingADeviceOrElevenLabsVoicePersistsAndAppliesTheSameVoice() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(T1000Settings(aiProvider = AiProvider.OPENAI_COMPATIBLE, selectedModel = null)),
            )
            whenever(settings.speechVoiceGenderOverrides).thenReturn(flowOf(emptyMap()))
            val speaker = mock<Speaker>()
            whenever(speaker.availableVoices).thenReturn(MutableStateFlow(emptyList()))
            whenever(speaker.error).thenReturn(MutableStateFlow(null))
            val context = mock<Context>()
            whenever(context.packageName).thenReturn("com.aura.ai.debug")
            val messages = mock<MessageDao>()
            whenever(messages.observeCount()).thenReturn(flowOf(0))
            val taskHistory = mock<TaskHistoryDao>()
            whenever(taskHistory.observeCount()).thenReturn(flowOf(0))

            val viewModel = SettingsViewModel(
                settings = settings,
                ollama = mock<OllamaRepository>(),
                cloud = mock<CloudChatRepository>(),
                github = mock<GitHubCodingRepository>(),
                windowsAgent = mock<WindowsDesktopAgentClient>(),
                messages = messages,
                taskHistory = taskHistory,
                speaker = speaker,
                elevenLabsSpeech = mock<ElevenLabsSpeechService>(),
                context = context,
            )
            store.put("settings", viewModel)
            advanceUntilIdle()

            val selectedVoiceId = "elevenlabs:voice_123456"
            viewModel.setSpeechVoice(selectedVoiceId)
            viewModel.setAustrianVoiceDesignStyle("raspy")
            advanceUntilIdle()

            verify(settings).setSpeechVoice(selectedVoiceId)
            verify(settings).setAustrianVoiceDesignStyle("raspy")
            verify(speaker).selectVoice(selectedVoiceId)
            assertTrue(viewModel.speechError.value == null)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }
}

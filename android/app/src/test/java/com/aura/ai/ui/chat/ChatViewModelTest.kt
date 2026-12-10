package com.aura.ai.ui.chat

import android.content.Context
import androidx.lifecycle.ViewModelStore
import com.aura.ai.agent.Observation
import com.aura.ai.agent.Plan
import com.aura.ai.agent.task.TaskCheckpoint
import com.aura.ai.agent.task.TaskCheckpointStore
import com.aura.ai.agent.task.TaskContextTurn
import com.aura.ai.data.local.entity.TaskOutcome
import com.aura.ai.data.local.entity.TaskRunStatus
import com.aura.ai.agent.AgentEvent
import com.aura.ai.agent.AgentPhase
import com.aura.ai.agent.AgentScreen
import com.aura.ai.agent.AgentOrchestrator
import com.aura.ai.agent.MemoryTeachingCommand
import com.aura.ai.data.local.dao.MessageDao
import com.aura.ai.data.local.entity.MessageEntity
import com.aura.ai.data.local.entity.MessageContextPolicy
import com.aura.ai.data.local.entity.MessageRole
import com.aura.ai.data.remote.ollama.OllamaError
import com.aura.ai.data.remote.ollama.OllamaModel
import com.aura.ai.data.remote.ollama.OllamaRepository
import com.aura.ai.data.remote.ollama.OllamaResult
import com.aura.ai.data.settings.AiProvider
import com.aura.ai.data.settings.PreferredLocalModel
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import com.aura.ai.voice.Speaker
import com.aura.ai.voice.SpeechEvent
import com.aura.ai.voice.SpeechToText
import com.aura.ai.voice.state.VoiceState
import com.aura.ai.voice.state.VoiceStateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {
    @Test
    fun interruptedVoiceReplyIsRestoredWithItsInterruptionStatus() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val interrupted = MessageEntity(
                id = 42,
                role = MessageRole.ASSISTANT,
                content = "I found the first issue.",
                traceJson = MessageContextPolicy.interruptedAssistantTrace(),
            )
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(listOf(interrupted)))
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(flowOf(T1000Settings(voiceRepliesEnabled = false)))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))

            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = mock(),
                settings = settings,
                ollama = mock(),
                messages = messages,
                speech = mock<SpeechToText>(),
                speaker = speaker,
                context = mock<Context>(),
            )
            advanceUntilIdle()

            val restored = viewModel.state.value.turns.single()
            assertEquals("I found the first issue.", restored.text)
            assertTrue(restored.interrupted)
            assertFalse(restored.error)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun tapToTalkUsesTheFinalCandidateThatMatchesLiveSpeech() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val orchestrator = mock<AgentOrchestrator>()
            whenever(orchestrator.runVoice(eq("tell me the time"), any())).thenReturn(
                flowOf(AgentEvent.Answer("It is ten o'clock.")),
            )
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(T1000Settings(selectedModel = "test-model", voiceRepliesEnabled = false)),
            )
            val speech = mock<SpeechToText>()
            whenever(speech.isAvailable()).thenReturn(true)
            whenever(speech.listen()).thenReturn(
                flowOf(
                    SpeechEvent.Partial("tell me the time"),
                    SpeechEvent.Final(
                        text = "what time is the",
                        alternatives = listOf("what time is the", "tell me the time"),
                    ),
                ),
            )
            val messages = InMemoryMessageDao()
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            whenever(speaker.speakAndWait("The joke is ready.", 60_000, true)).thenReturn(true)
            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = orchestrator,
                settings = settings,
                ollama = mock(),
                messages = messages,
                speech = speech,
                speaker = speaker,
                context = mock<Context>(),
            )
            advanceUntilIdle()

            viewModel.toggleListening()
            advanceUntilIdle()

            assertEquals("tell me the time", messages.saved.first { it.role == MessageRole.USER }.content)
            verify(orchestrator).runVoice(eq("tell me the time"), any())
            verify(orchestrator, never()).run(eq("tell me the time"), any())
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun emptySpeechRecognitionResultShowsActionableFeedback() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(flowOf(T1000Settings(wakeWordEnabled = false)))
            val speech = mock<SpeechToText>()
            whenever(speech.isAvailable()).thenReturn(true)
            whenever(speech.listen()).thenReturn(
                flowOf(SpeechEvent.Final(text = "", alternatives = emptyList())),
            )
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(emptyList()))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = mock(),
                settings = settings,
                ollama = mock(),
                messages = messages,
                speech = speech,
                speaker = speaker,
                context = mock<Context>(),
            )
            advanceUntilIdle()

            viewModel.toggleListening()
            advanceUntilIdle()

            assertEquals(
                "I didn't catch any words. Try again, and check Aura's microphone or speech-language settings if it keeps happening.",
                viewModel.state.value.banner,
            )
            assertFalse(viewModel.state.value.listening)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun speechRecognitionErrorKeepsLastPartialTranscriptVisible() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(flowOf(T1000Settings(wakeWordEnabled = false)))
            val speech = mock<SpeechToText>()
            whenever(speech.isAvailable()).thenReturn(true)
            whenever(speech.listen()).thenReturn(
                flowOf(
                    SpeechEvent.Partial("what is five"),
                    SpeechEvent.Error("Speech recognition service disconnected."),
                ),
            )
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(emptyList()))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = mock(),
                settings = settings,
                ollama = mock(),
                messages = messages,
                speech = speech,
                speaker = speaker,
                context = mock<Context>(),
            )
            advanceUntilIdle()

            viewModel.toggleListening()
            advanceUntilIdle()

            assertEquals("what is five", viewModel.state.value.partialSpeech)
            assertEquals("Speech recognition service disconnected.", viewModel.state.value.banner)
            assertFalse(viewModel.state.value.listening)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun voiceReplyStartsSpeakingBeforeModelGenerationCompletes() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val allowModelToFinish = CompletableDeferred<Unit>()
            val orchestrator = mock<AgentOrchestrator>()
            whenever(orchestrator.runVoice(eq("tell me a joke"), any())).thenReturn(flow {
                emit(AgentEvent.Token("The joke is ready. "))
                allowModelToFinish.await()
                emit(AgentEvent.Answer("The joke is ready."))
            })
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(T1000Settings(selectedModel = "test-model", voiceRepliesEnabled = true)),
            )
            val speech = mock<SpeechToText>()
            whenever(speech.isAvailable()).thenReturn(true)
            whenever(speech.listen()).thenReturn(flowOf(SpeechEvent.Final("tell me a joke")))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = orchestrator,
                settings = settings,
                ollama = mock(),
                messages = InMemoryMessageDao(),
                speech = speech,
                speaker = speaker,
                context = mock<Context>(),
            )
            advanceUntilIdle()

            viewModel.toggleListening()
            runCurrent()

            verify(speaker).speakAndWait("The joke is ready.", 60_000, true)
            assertTrue(viewModel.state.value.busy)

            allowModelToFinish.complete(Unit)
            advanceUntilIdle()
            assertFalse(viewModel.state.value.busy)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun waitsForAssistantSpeechBeforeFinishingTheChatTurn() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val orchestrator = mock<AgentOrchestrator>()
            whenever(orchestrator.run(eq("Say hello"), any())).thenReturn(
                flowOf(AgentEvent.Answer("Hello there.")),
            )
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(T1000Settings(selectedModel = "test-model", voiceRepliesEnabled = true)),
            )
            val messages = InMemoryMessageDao()
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            whenever(speaker.speakAndWait("Hello there.", 60_000, false)).thenReturn(true)
            val viewModel = newViewModel(orchestrator, settings, messages, speaker)
            advanceUntilIdle()

            viewModel.send("Say hello")
            advanceUntilIdle()

            verify(speaker).speakAndWait("Hello there.", 60_000, false)
            verify(speaker, never()).speak("Hello there.")
            assertFalse(viewModel.state.value.busy)
            assertEquals(1, messages.saved.count { it.role == MessageRole.ASSISTANT })
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun completedLocalAnswerClosesTheActiveAnsweringTrace() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val orchestrator = mock<AgentOrchestrator>()
            whenever(orchestrator.run(eq("Reply"), any())).thenReturn(
                flowOf(
                    AgentEvent.Phase(AgentPhase.EXECUTE, "Answering directly"),
                    AgentEvent.Answer("AURA_PHONE_LOCAL_OK"),
                ),
            )
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(T1000Settings(selectedModel = "qwen3:1.7b", voiceRepliesEnabled = false)),
            )
            val messages = InMemoryMessageDao()
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val viewModel = newViewModel(orchestrator, settings, messages, speaker)
            advanceUntilIdle()

            viewModel.send("Reply")
            advanceUntilIdle()

            val answer = viewModel.state.value.turns.last()
            assertEquals("AURA_PHONE_LOCAL_OK", answer.text)
            assertFalse(answer.streaming)
            assertEquals(TraceStatus.OK, answer.trace.last().status)
            assertFalse(viewModel.state.value.busy)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun failedRequestMarksTheActiveTraceAsFailed() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val orchestrator = mock<AgentOrchestrator>()
            whenever(orchestrator.run(eq("Reply"), any())).thenReturn(
                flowOf(
                    AgentEvent.Phase(AgentPhase.EXECUTE, "Answering directly"),
                    AgentEvent.Failed("The PC model did not answer."),
                ),
            )
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(T1000Settings(selectedModel = "qwen3:1.7b", voiceRepliesEnabled = false)),
            )
            val messages = InMemoryMessageDao()
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val viewModel = newViewModel(orchestrator, settings, messages, speaker)
            advanceUntilIdle()

            viewModel.send("Reply")
            advanceUntilIdle()

            val answer = viewModel.state.value.turns.last()
            assertEquals("The PC model did not answer.", answer.text)
            assertTrue(answer.error)
            assertEquals(TraceStatus.FAIL, answer.trace.last().status)
            assertFalse(viewModel.state.value.busy)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun selectedLocalOllamaModelIsCheckedAgainstTheLiveServer() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(
                    T1000Settings(
                        aiProvider = AiProvider.OLLAMA,
                        ollamaBaseUrl = "http://192.168.8.16:11434",
                        selectedModel = "qwen3:1.7b",
                    ),
                ),
            )
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(emptyList()))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val ollama = mock<OllamaRepository>()
            whenever(ollama.listModels("http://192.168.8.16:11434")).thenReturn(
                OllamaResult.Success(listOf(OllamaModel("qwen3:1.7b"))),
            )
            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = mock(),
                settings = settings,
                ollama = ollama,
                messages = messages,
                speech = mock<SpeechToText>(),
                speaker = speaker,
                context = mock<Context>(),
            )
            advanceUntilIdle()

            assertTrue(viewModel.state.value.modelReady)
            assertEquals("PC model · qwen3:1.7b", viewModel.state.value.modelName)
            assertEquals(LocalOllamaConnectionStatus.CONNECTED, viewModel.state.value.localOllamaConnectionStatus)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun reportsAMissingModelInsteadOfSubstitutingAnInstalledOne() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val baseUrl = "http://192.168.8.16:11435"
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(
                    T1000Settings(
                        aiProvider = AiProvider.OLLAMA,
                        ollamaBaseUrl = baseUrl,
                        selectedModel = PreferredLocalModel.TAG,
                    ),
                ),
            )
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(emptyList()))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val ollama = mock<OllamaRepository>()
            whenever(ollama.listModels(baseUrl)).thenReturn(
                OllamaResult.Success(listOf(OllamaModel("qwen3:4b-q4_K_M"), OllamaModel("qwen3:1.7b"))),
            )

            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = mock(),
                settings = settings,
                ollama = ollama,
                messages = messages,
                speech = mock<SpeechToText>(),
                speaker = speaker,
                context = mock<Context>(),
            )
            advanceUntilIdle()

            // WizardLM is missing on the PC; Aura must not save or answer with Qwen instead.
            verify(settings, never()).setModel(any())
            assertEquals(LocalOllamaConnectionStatus.MODEL_MISSING, viewModel.state.value.localOllamaConnectionStatus)
            val message = viewModel.state.value.providerSetupMessage.orEmpty()
            assertTrue(message.contains("did not list the saved model ${PreferredLocalModel.TAG}"))
            assertTrue(message.contains("The PC lists: qwen3:4b-q4_K_M, qwen3:1.7b."))
            assertTrue(message.contains("did not switch models on its own"))
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun canonicalizesAnInstalledLocalModelAliasBeforeChat() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val baseUrl = "http://192.168.8.16:11435"
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(
                    T1000Settings(
                        aiProvider = AiProvider.OLLAMA,
                        ollamaBaseUrl = baseUrl,
                        selectedModel = "qwen3:4b",
                    ),
                ),
            )
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(emptyList()))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val ollama = mock<OllamaRepository>()
            whenever(ollama.listModels(baseUrl)).thenReturn(
                OllamaResult.Success(listOf(OllamaModel("qwen3:4b-q4_K_M"))),
            )

            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = mock(),
                settings = settings,
                ollama = ollama,
                messages = messages,
                speech = mock<SpeechToText>(),
                speaker = speaker,
                context = mock<Context>(),
            )
            advanceUntilIdle()

            verify(settings).setModel("qwen3:4b-q4_K_M")
            assertEquals("PC model · qwen3:4b-q4_K_M", viewModel.state.value.modelName)
            assertEquals(LocalOllamaConnectionStatus.CONNECTED, viewModel.state.value.localOllamaConnectionStatus)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun unreachableLocalOllamaShowsAnActionableConnectionMessage() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(
                    T1000Settings(
                        aiProvider = AiProvider.OLLAMA,
                        ollamaBaseUrl = "http://192.168.8.16:11435",
                        selectedModel = "qwen3:4b-q4_K_M",
                    ),
                ),
            )
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(emptyList()))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val ollama = mock<OllamaRepository>()
            whenever(ollama.listModels("http://192.168.8.16:11435")).thenReturn(
                OllamaResult.Failure(OllamaError.Unreachable("http://192.168.8.16:11435", "connection refused")),
            )

            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = mock(),
                settings = settings,
                ollama = ollama,
                messages = messages,
                speech = mock<SpeechToText>(),
                speaker = speaker,
                context = mock<Context>(),
            )
            advanceUntilIdle()

            assertEquals(LocalOllamaConnectionStatus.UNREACHABLE, viewModel.state.value.localOllamaConnectionStatus)
            assertFalse(viewModel.state.value.cloudFallbackConfigured)
            assertTrue(viewModel.state.value.providerSetupMessage.orEmpty().contains("same Wi-Fi"))
            assertTrue(viewModel.state.value.providerSetupMessage.orEmpty().contains("192.168.8.16:11435"))
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun localOllamaStatusCanRecoverWhenTheChatScreenResumes() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val baseUrl = "http://192.168.8.16:11435"
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                MutableStateFlow(
                    T1000Settings(
                        aiProvider = AiProvider.OLLAMA,
                        ollamaBaseUrl = baseUrl,
                        selectedModel = "qwen3:1.7b",
                    ),
                ),
            )
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(emptyList()))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val ollama = mock<OllamaRepository>()
            whenever(ollama.listModels(baseUrl)).thenReturn(
                OllamaResult.Failure(OllamaError.Unreachable(baseUrl, "connection refused")),
                OllamaResult.Success(listOf(OllamaModel("qwen3:1.7b"))),
            )
            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = mock(),
                settings = settings,
                ollama = ollama,
                messages = messages,
                speech = mock<SpeechToText>(),
                speaker = speaker,
                context = mock<Context>(),
            )
            advanceUntilIdle()
            assertEquals(LocalOllamaConnectionStatus.UNREACHABLE, viewModel.state.value.localOllamaConnectionStatus)

            viewModel.refreshLocalOllamaStatus()
            advanceUntilIdle()

            verify(ollama, times(2)).listModels(baseUrl)
            assertEquals(LocalOllamaConnectionStatus.CONNECTED, viewModel.state.value.localOllamaConnectionStatus)
            assertEquals(null, viewModel.state.value.providerSetupMessage)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun configuredCloudFallbackCountsAsReadyWhenLocalModelIsNotSelected() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(
                    T1000Settings(
                        aiProvider = AiProvider.OLLAMA,
                        selectedModel = null,
                        cloudModel = "openrouter/test-model",
                        automaticProviderFallback = true,
                    ),
                ),
            )
            whenever(settings.hasCloudApiKey()).thenReturn(true)
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(emptyList()))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = mock(),
                settings = settings,
                ollama = mock(),
                messages = messages,
                speech = mock<SpeechToText>(),
                speaker = speaker,
                context = mock<Context>(),
            )
            advanceUntilIdle()

            assertTrue(viewModel.state.value.modelReady)
            assertEquals("Auto fallback · cloud · openrouter/test-model", viewModel.state.value.modelName)
            assertEquals(LocalOllamaConnectionStatus.UNREACHABLE, viewModel.state.value.localOllamaConnectionStatus)
            assertTrue(viewModel.state.value.cloudFallbackConfigured)
            assertEquals(null, viewModel.state.value.providerSetupMessage)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun enablingHandsFreeAlsoEnablesSpokenReplies() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(flowOf(T1000Settings(voiceRepliesEnabled = false)))
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(emptyList()))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val viewModel = newViewModel(mock(), settings, messages, speaker)
            advanceUntilIdle()

            viewModel.setWakeWordEnabled(true)
            advanceUntilIdle()

            verify(settings).setWakeWord(true)
            verify(settings).setVoiceReplies(true)
            assertTrue(viewModel.state.value.voiceRepliesEnabled)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun handsFreeStateAndTransientSpeechFeedbackAreReflectedInChatUi() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(flowOf(T1000Settings(wakeWordEnabled = true)))
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(emptyList()))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val voiceState = VoiceStateManager()
            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = mock(),
                settings = settings,
                ollama = mock(),
                messages = messages,
                speech = mock(),
                speaker = speaker,
                context = mock<Context>(),
                voiceStateManager = voiceState,
            )
            advanceUntilIdle()

            assertTrue(viewModel.state.value.wakeWordEnabled)
            assertEquals(VoiceState.INACTIVE, viewModel.state.value.voiceState)
            voiceState.transitionTo(VoiceState.LISTENING)
            advanceUntilIdle()
            assertEquals(VoiceState.LISTENING, viewModel.state.value.voiceState)

            voiceState.showTranscriptPreview("yo yo yo, what time is it?")
            advanceUntilIdle()
            assertEquals("yo yo yo, what time is it?", viewModel.state.value.voiceTranscriptPreview)

            voiceState.clearTranscriptPreview()
            advanceUntilIdle()
            assertEquals("", viewModel.state.value.voiceTranscriptPreview)

            voiceState.showError("Offline speech model could not load. Retrying in 2s.")
            advanceUntilIdle()
            assertEquals("Offline speech model could not load. Retrying in 2s.", viewModel.state.value.voiceErrorMessage)

            voiceState.clearError()
            advanceUntilIdle()
            assertEquals(null, viewModel.state.value.voiceErrorMessage)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun clearingChatScreenDoesNotShutdownSharedSpeakerUsedByWakeService() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(flowOf(T1000Settings()))
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(emptyList()))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val viewModel = newViewModel(mock(), settings, messages, speaker)
            advanceUntilIdle()
            val store = ViewModelStore().apply { put("chat", viewModel) }

            store.clear()

            verify(speaker, never()).shutdown()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun stopCancelsTheAgentStreamAndShowsThatTheResponseWasStopped() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val orchestrator = mock<AgentOrchestrator>()
            whenever(orchestrator.run(eq("write a summary"), any())).thenReturn(
                flow {
                    emit(AgentEvent.Token("A partial answer"))
                    awaitCancellation()
                },
            )
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(flowOf(T1000Settings(selectedModel = null)))
            val savedMessages = mutableListOf<MessageEntity>()
            val messages = object : MessageDao {
                override suspend fun insert(message: MessageEntity): Long {
                    savedMessages += message
                    return savedMessages.size.toLong()
                }

                override fun observeAll() = flowOf(emptyList<MessageEntity>())
                override suspend fun recent(limit: Int) = emptyList<MessageEntity>()
                override fun observeCount() = flowOf(savedMessages.size)
                override suspend fun clear() = Unit
            }
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = orchestrator,
                settings = settings,
                ollama = mock(),
                messages = messages,
                speech = mock<SpeechToText>(),
                speaker = speaker,
                context = mock<Context>(),
            )
            advanceUntilIdle()

            viewModel.send("write a summary")
            assertTrue(viewModel.state.value.busy)
            viewModel.cancelRequest()
            advanceUntilIdle()

            val response = viewModel.state.value.turns.last { !it.isUser }
            assertFalse(viewModel.state.value.busy)
            assertFalse(response.streaming)
            assertFalse(response.error)
            assertTrue(response.text.contains("Response stopped."))
            assertTrue(response.text.startsWith("A partial answer"))
            assertEquals(2, savedMessages.size)
            assertEquals(MessageRole.USER, savedMessages[0].role)
            assertEquals(MessageRole.ASSISTANT, savedMessages[1].role)
            assertEquals(response.text, savedMessages[1].content)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun wakePhraseCommandCanReachAgentWithoutAConnectedModel() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val orchestrator = mock<AgentOrchestrator>()
            whenever(orchestrator.runVoice(eq("What is my battery level?"), any()))
                .thenReturn(flowOf(AgentEvent.Answer("Battery: 72%")))
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(flowOf(T1000Settings(selectedModel = null)))
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(emptyList()))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val viewModel = ChatViewModel(
                checkpoints = noOpCheckpoints(),
                orchestrator = orchestrator,
                settings = settings,
                ollama = mock(),
                messages = messages,
                speech = mock<SpeechToText>(),
                speaker = speaker,
                context = mock<Context>(),
            )
            advanceUntilIdle()

            assertFalse(viewModel.state.value.modelReady)
            assertTrue(viewModel.state.value.providerSetupMessage.orEmpty().contains("same Wi-Fi"))
            assertTrue(viewModel.state.value.historyLoaded)
            viewModel.activateFromWakePhrase("What is my battery level?")
            advanceUntilIdle()

            verify(orchestrator).runVoice(eq("What is my battery level?"), any())
            verify(orchestrator, never()).run(eq("What is my battery level?"), any())
            val answer = viewModel.state.value.turns.last { !it.isUser }
            assertEquals("Battery: 72%", answer.text)
            assertFalse(answer.error)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun voiceReplyReportsPlaybackFailureInsteadOfSilentlyCompleting() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val orchestrator = mock<AgentOrchestrator>()
            whenever(orchestrator.runVoice(eq("Say hello"), any()))
                .thenReturn(flowOf(AgentEvent.Answer("Hello there.")))
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(T1000Settings(selectedModel = "test-model", voiceRepliesEnabled = true)),
            )
            val messages = InMemoryMessageDao()
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            whenever(speaker.speakAndWait("Hello there.", 60_000, true)).thenReturn(false)
            val viewModel = newViewModel(orchestrator, settings, messages, speaker)
            advanceUntilIdle()

            viewModel.activateFromWakePhrase("Say hello")
            advanceUntilIdle()

            assertTrue(viewModel.state.value.speechNote.orEmpty().contains("couldn't speak this reply"))
            assertTrue(viewModel.state.value.banner == null)
            assertEquals("Hello there.", messages.saved.last { it.role == MessageRole.ASSISTANT }.content)
            verify(speaker).stop()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun internalScreenNavigationRequestReachesTheUi() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val orchestrator = mock<AgentOrchestrator>()
            whenever(orchestrator.run(eq("Open settings"), any())).thenReturn(
                flowOf(
                    AgentEvent.NavigateToScreen(AgentScreen.SETTINGS),
                    AgentEvent.Answer("Opening Settings."),
                ),
            )
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(flowOf(T1000Settings(selectedModel = null)))
            val messages = mock<MessageDao>()
            whenever(messages.observeAll()).thenReturn(flowOf(emptyList()))
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val viewModel = newViewModel(orchestrator, settings, messages, speaker)
            advanceUntilIdle()

            val navigation = async { viewModel.navigationRequests.first() }
            viewModel.send("Open settings")
            advanceUntilIdle()

            assertEquals(AgentScreen.SETTINGS, navigation.await())
            assertEquals("Opening Settings.", viewModel.state.value.turns.last().text)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun providerFailureCanBeRetriedAfterReopenWithoutDuplicatingPromptOrUsingFailureAsContext() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val orchestrator = mock<AgentOrchestrator>()
            var receivedHistory = emptyList<Pair<String, String>>()
            var runCount = 0
            whenever(orchestrator.run(eq("Summarize this page"), any())).thenAnswer { invocation ->
                receivedHistory = invocation.getArgument(1)
                runCount++
                if (runCount == 1) {
                    flowOf(AgentEvent.Failed("Cloud provider timed out."))
                } else {
                    flowOf(AgentEvent.Answer("Page summary."))
                }
            }
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(flowOf(T1000Settings(selectedModel = "test-model")))
            val messages = InMemoryMessageDao()
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            whenever(speaker.speakAndWait("Cloud provider timed out.", 60_000, false)).thenReturn(true)

            val firstViewModel = newViewModel(orchestrator, settings, messages, speaker)
            advanceUntilIdle()
            firstViewModel.send("Summarize this page")
            advanceUntilIdle()

            val savedFailure = messages.saved.single { it.role == MessageRole.ASSISTANT }
            assertEquals("Cloud provider timed out.", savedFailure.content)
            assertEquals("{\"error\":true}", savedFailure.traceJson)

            val reopenedViewModel = newViewModel(orchestrator, settings, messages, speaker)
            advanceUntilIdle()
            assertTrue(reopenedViewModel.state.value.turns.last().error)

            reopenedViewModel.retry(savedFailure.id)
            advanceUntilIdle()

            assertFalse(receivedHistory.any { it.second == "Cloud provider timed out." })
            assertEquals(1, messages.saved.count { it.role == MessageRole.USER })
            assertEquals(2, messages.saved.count { it.role == MessageRole.ASSISTANT })
            assertEquals("Page summary.", reopenedViewModel.state.value.turns.last().text)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun successfulChatTurnsPersistAndTheNextRequestReceivesTheirConversationHistory() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val receivedHistories = mutableListOf<List<Pair<String, String>>>()
            val orchestrator = mock<AgentOrchestrator>()
            whenever(orchestrator.run(any(), any())).thenAnswer { invocation ->
                val prompt = invocation.getArgument<String>(0)
                receivedHistories += invocation.getArgument<List<Pair<String, String>>>(1)
                flowOf(
                    AgentEvent.Answer(
                        if (prompt == "Hi Aura") "Hey, Shawn." else "You said hi to Aura.",
                    ),
                )
            }
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(T1000Settings(selectedModel = "test-model", voiceRepliesEnabled = false)),
            )
            whenever(settings.hasCloudApiKey()).thenReturn(true)
            val messages = InMemoryMessageDao()
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val viewModel = newViewModel(orchestrator, settings, messages, speaker)
            advanceUntilIdle()

            viewModel.send("Hi Aura")
            advanceUntilIdle()
            viewModel.send("What did I say?")
            advanceUntilIdle()

            assertEquals(emptyList<Pair<String, String>>(), receivedHistories[0])
            assertEquals(
                listOf("user" to "Hi Aura", "assistant" to "Hey, Shawn."),
                receivedHistories[1],
            )
            assertEquals(
                listOf(MessageRole.USER, MessageRole.ASSISTANT, MessageRole.USER, MessageRole.ASSISTANT),
                messages.saved.map(MessageEntity::role),
            )
            assertEquals("You said hi to Aura.", messages.saved.last().content)
            assertFalse(viewModel.state.value.busy)
            assertEquals("You said hi to Aura.", viewModel.state.value.turns.last().text)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun sensitiveMemoryRequestIsRedactedInPersistentChatHistory() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val orchestrator = mock<AgentOrchestrator>()
            whenever(orchestrator.run(any(), any())).thenReturn(
                flowOf(AgentEvent.Answer("I can't save API keys as memory.")),
            )
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(
                flowOf(T1000Settings(selectedModel = "test-model", voiceRepliesEnabled = false)),
            )
            val messages = InMemoryMessageDao()
            val speaker = mock<Speaker>()
            whenever(speaker.isSpeaking).thenReturn(MutableStateFlow(false))
            val viewModel = newViewModel(orchestrator, settings, messages, speaker)
            advanceUntilIdle()

            val secretRequest = "remember that my API key is sk-or-v1-1234567890abcdef"
            viewModel.send(secretRequest)
            advanceUntilIdle()

            assertEquals(
                MemoryTeachingCommand.REDACTED_HISTORY_TEXT,
                viewModel.state.value.turns.first { it.isUser }.text,
            )
            assertEquals(
                MemoryTeachingCommand.REDACTED_HISTORY_TEXT,
                messages.saved.first { it.role == MessageRole.USER }.content,
            )
            assertFalse(messages.saved.any { it.content.contains("sk-or-v1-1234567890abcdef") })
            verify(orchestrator).run(eq(secretRequest), any())
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun newViewModel(
        orchestrator: AgentOrchestrator,
        settings: SettingsRepository,
        messages: MessageDao,
        speaker: Speaker,
        ollama: OllamaRepository = mock(),
    ) = ChatViewModel(
                checkpoints = noOpCheckpoints(),
        orchestrator = orchestrator,
        settings = settings,
        ollama = ollama,
        messages = messages,
        speech = mock<SpeechToText>(),
        speaker = speaker,
        context = mock<Context>(),
    )

    private class InMemoryMessageDao : MessageDao {
        private val records = MutableStateFlow(emptyList<MessageEntity>())
        val saved: List<MessageEntity> get() = records.value

        override suspend fun insert(message: MessageEntity): Long {
            val id = (records.value.maxOfOrNull { it.id } ?: 0L) + 1L
            records.value = records.value + message.copy(id = id)
            return id
        }

        override fun observeAll(): Flow<List<MessageEntity>> = records

        override suspend fun recent(limit: Int): List<MessageEntity> = records.value
            .sortedByDescending { it.createdAt }
            .take(limit)

        override fun observeCount(): Flow<Int> = records.map { it.size }

        override suspend fun clear() {
            records.value = emptyList()
        }
    }
}


/**
 * No unfinished task in these tests. It is a real object rather than a mock because a mocked
 * suspend function returns null, which the coroutine machinery cannot accept.
 */
private fun noOpCheckpoints(): TaskCheckpointStore = object : TaskCheckpointStore {
    override suspend fun start(
        request: String,
        objective: String,
        successCriteria: List<String>,
        plan: Plan,
        context: List<TaskContextTurn>,
        startedAt: Long,
        now: Long,
    ): Long = 0L

    override suspend fun replacePlan(taskId: Long, plan: Plan, now: Long) = Unit

    override suspend fun recordStep(taskId: Long, stepIndex: Int, observation: Observation, now: Long) = Unit

    override suspend fun finish(
        taskId: Long,
        status: TaskRunStatus,
        outcome: TaskOutcome,
        transcript: String,
        observations: List<Observation>,
        completedStepIndexes: List<Int>,
        now: Long,
    ) = Unit

    override suspend fun cancel(taskId: Long, now: Long) = Unit

    override suspend fun discard(taskId: Long, now: Long) = Unit

    override suspend fun findInterrupted(): TaskCheckpoint? = null
}

package com.aura.ai.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModelStore
import com.aura.ai.agent.tool.WindowsDesktopAgentClient
import com.aura.ai.coding.data.repository.GitHubCodingRepository
import com.aura.ai.data.local.dao.MessageDao
import com.aura.ai.data.local.dao.TaskHistoryDao
import com.aura.ai.data.remote.CloudChatRepository
import com.aura.ai.data.remote.ollama.OllamaRepository
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import com.aura.ai.voice.AustrianVoiceDesignStyle
import com.aura.ai.voice.ElevenLabsSpeechService
import com.aura.ai.voice.ElevenLabsVoice
import com.aura.ai.voice.ElevenLabsVoiceDesignPreview
import com.aura.ai.voice.Speaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsElevenLabsAutoLoadTest {
    @Test
    fun existingOptionThreeIsSelectedWithoutSavingDuplicateOrRegenerating() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(flowOf(T1000Settings()))
            whenever(settings.speechVoiceGenderOverrides).thenReturn(flowOf(emptyMap()))
            whenever(settings.hasElevenLabsApiKey()).thenReturn(true)
            whenever(settings.elevenLabsApiKey()).thenReturn("saved-elevenlabs-api-key")
            val speaker = mock<Speaker>()
            whenever(speaker.availableVoices).thenReturn(MutableStateFlow(emptyList()))
            whenever(speaker.error).thenReturn(MutableStateFlow(null))
            val elevenLabs = mock<ElevenLabsSpeechService>()
            whenever(elevenLabs.loadSavedVoices("saved-elevenlabs-api-key")).thenReturn(
                listOf(
                    ElevenLabsVoice(
                        id = "TqK0pPhqb2Kaoa1VWUMI",
                        name = "Aura Austrian Male — Option 3",
                        gender = "male",
                        category = "generated",
                        accent = "Austrian German",
                    ),
                ),
            )
            val context = mock<Context>()
            whenever(context.packageName).thenReturn("com.aura.ai.debug")
            val messages = mock<MessageDao>()
            whenever(messages.observeCount()).thenReturn(flowOf(0))
            val history = mock<TaskHistoryDao>()
            whenever(history.observeCount()).thenReturn(flowOf(0))
            val viewModel = SettingsViewModel(
                settings = settings,
                ollama = mock<OllamaRepository>(),
                cloud = mock<CloudChatRepository>(),
                github = mock<GitHubCodingRepository>(),
                windowsAgent = mock<WindowsDesktopAgentClient>(),
                messages = messages,
                taskHistory = history,
                speaker = speaker,
                elevenLabsSpeech = elevenLabs,
                context = context,
            )
            store.put("settings", viewModel)
            advanceUntilIdle()

            viewModel.saveSelectedAustrianPreview3()
            advanceUntilIdle()

            verify(elevenLabs, never()).saveDesignedVoice(any(), any(), any(), any())
            verify(elevenLabs, never()).designVoice(any(), any(), any(), any())
            verify(settings, times(2)).setSpeechVoice("elevenlabs:TqK0pPhqb2Kaoa1VWUMI")
            verify(speaker, times(2)).selectVoice("elevenlabs:TqK0pPhqb2Kaoa1VWUMI")
            assertTrue(viewModel.elevenLabsUi.value.message.orEmpty().contains("No duplicate voice was saved"))
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun savedKeyLoadsVoicesButDoesNotSelectNonAustrianFallback() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(flowOf(T1000Settings()))
            whenever(settings.speechVoiceGenderOverrides).thenReturn(flowOf(emptyMap()))
            whenever(settings.hasElevenLabsApiKey()).thenReturn(true)
            whenever(settings.elevenLabsApiKey()).thenReturn("saved-elevenlabs-api-key")

            val speaker = mock<Speaker>()
            whenever(speaker.availableVoices).thenReturn(MutableStateFlow(emptyList()))
            whenever(speaker.error).thenReturn(MutableStateFlow(null))
            whenever(speaker.speakAndWait(AustrianVoiceDesignStyle.SHORT_PREVIEW_TEXT)).thenReturn(true)

            val elevenLabs = mock<ElevenLabsSpeechService>()
            whenever(elevenLabs.loadSavedVoices("saved-elevenlabs-api-key")).thenReturn(
                listOf(ElevenLabsVoice("voice_123456", "Trailer Voice", "male", "cloned")),
            )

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
                elevenLabsSpeech = elevenLabs,
                context = context,
            )
            store.put("settings", viewModel)

            val voices = viewModel.speechVoices.first { options ->
                options.any { it.id == "elevenlabs:voice_123456" }
            }

            assertTrue(viewModel.elevenLabsUi.value.keyConfigured)
            val loadedVoice = voices.first { it.id == "elevenlabs:voice_123456" }
            assertEquals("Male voice · Trailer Voice · ElevenLabs", loadedVoice.label)
            assertEquals("male", loadedVoice.gender)
            assertTrue(viewModel.elevenLabsUi.value.message.orEmpty().contains("Loaded 1 ElevenLabs voices"))
            verify(elevenLabs).loadSavedVoices("saved-elevenlabs-api-key")
            verify(settings).elevenLabsApiKey()
            assertTrue(viewModel.elevenLabsUi.value.message.orEmpty().contains("Your chosen phone voice remains active"))
            verify(settings, never()).setSpeechVoice(any())
            verify(speaker, never()).selectVoice(loadedVoice.id)
            verify(settings, never()).saveElevenLabsApiKey(any())

            viewModel.previewSpeechVoice(loadedVoice.id)
            testScheduler.advanceUntilIdle()
            verify(speaker).selectVoice(loadedVoice.id)
            verify(speaker).speakAndWait(AustrianVoiceDesignStyle.SHORT_PREVIEW_TEXT)
            verify(speaker, times(2)).selectVoice("")
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun savedAustrianSampleAppearsAsMaleAndBecomesTheSelectedReplyVoice() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(flowOf(T1000Settings()))
            whenever(settings.speechVoiceGenderOverrides).thenReturn(flowOf(emptyMap()))
            whenever(settings.hasElevenLabsApiKey()).thenReturn(true)
            whenever(settings.elevenLabsApiKey()).thenReturn("saved-elevenlabs-api-key")

            val speaker = mock<Speaker>()
            whenever(speaker.availableVoices).thenReturn(MutableStateFlow(emptyList()))
            whenever(speaker.error).thenReturn(MutableStateFlow(null))

            val style = AustrianVoiceDesignStyle.RASPY
            val previewText = AustrianVoiceDesignStyle.PREVIEW_TEXT
            val preview = ElevenLabsVoiceDesignPreview(
                generatedVoiceId = "generated_123456",
                audioBase64 = "YXVkaW8=",
                index = 2,
                styleId = style.id,
            )
            val savedVoiceId = "voice_123456"
            val elevenLabs = mock<ElevenLabsSpeechService>()
            whenever(elevenLabs.loadSavedVoices("saved-elevenlabs-api-key")).thenReturn(
                emptyList(),
                listOf(ElevenLabsVoice(
                    id = savedVoiceId,
                    name = "Aura Austrian Male · Raspy Gravelly 2",
                    gender = "male",
                    category = "generated",
                    accent = "Austrian German",
                )),
            )
            whenever(
                elevenLabs.designVoice(
                    apiKey = "saved-elevenlabs-api-key",
                    voiceDescription = style.description,
                    previewText = previewText,
                    styleId = style.id,
                ),
            ).thenReturn(listOf(preview))
            whenever(
                elevenLabs.saveDesignedVoice(
                    apiKey = "saved-elevenlabs-api-key",
                    generatedVoiceId = preview.generatedVoiceId,
                    voiceName = "${style.voiceName} ${preview.index}",
                    voiceDescription = style.description,
                ),
            ).thenReturn(savedVoiceId)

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
                elevenLabsSpeech = elevenLabs,
                context = context,
            )
            store.put("settings", viewModel)
            advanceUntilIdle()

            viewModel.designAustrianDeepMaleVoice(style)
            advanceUntilIdle()
            assertEquals(listOf(preview), viewModel.elevenLabsUi.value.designPreviews)

            viewModel.saveDesignedVoice(preview)
            advanceUntilIdle()

            val selectedId = "elevenlabs:$savedVoiceId"
            val voices = viewModel.speechVoices.first { options -> options.any { it.id == selectedId } }
            val savedOption = voices.first { it.id == selectedId }
            assertEquals("male", savedOption.gender)
            assertTrue(savedOption.label.startsWith("Male voice · Austrian German"))
            assertTrue(viewModel.elevenLabsUi.value.message.orEmpty().contains("listed under Male voices"))
            verify(settings).setSpeechVoice(selectedId)
            verify(speaker).selectVoice(selectedId)
            verify(elevenLabs).designVoice(
                apiKey = "saved-elevenlabs-api-key",
                voiceDescription = style.description,
                previewText = previewText,
                styleId = style.id,
            )
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }
}

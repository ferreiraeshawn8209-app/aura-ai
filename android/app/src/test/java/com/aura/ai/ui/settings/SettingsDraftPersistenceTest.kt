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
import com.aura.ai.voice.ElevenLabsSpeechService
import com.aura.ai.voice.Speaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsDraftPersistenceTest {
    @Test
    fun unrelatedSettingsUpdatesDoNotOverwriteAnEditedOllamaAddress() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val persistedSettings = MutableStateFlow(T1000Settings())
            val settings = mock<SettingsRepository>()
            whenever(settings.settings).thenReturn(persistedSettings)

            val speaker = mock<Speaker>()
            whenever(speaker.availableVoices).thenReturn(MutableStateFlow(emptyList()))
            whenever(speaker.error).thenReturn(MutableStateFlow(null))

            val messages = mock<MessageDao>()
            whenever(messages.observeCount()).thenReturn(flowOf(0))
            val taskHistory = mock<TaskHistoryDao>()
            whenever(taskHistory.observeCount()).thenReturn(flowOf(0))
            val context = mock<Context>()
            whenever(context.packageName).thenReturn("com.aura.ai.debug")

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

            viewModel.onUrlDraftChange("192.168.8.21:11434")
            persistedSettings.value = persistedSettings.value.copy(speechRatePercent = 110)

            assertEquals("192.168.8.21:11434", viewModel.conn.value.urlDraft)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }
}

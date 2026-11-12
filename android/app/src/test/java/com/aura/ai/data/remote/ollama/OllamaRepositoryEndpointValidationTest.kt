package com.aura.ai.data.remote.ollama

import com.aura.ai.data.settings.AiProvider
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class OllamaRepositoryEndpointValidationTest {
    @Test
    fun invalidApiPathIsRejectedBeforeAnyOllamaRequest() = runBlocking {
        val api = mock<OllamaApi>()
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(
            flowOf(
                T1000Settings(
                    aiProvider = AiProvider.OLLAMA,
                    ollamaBaseUrl = "http://192.168.8.16:11435/api",
                    ollamaLastLanBaseUrl = "http://192.168.8.16:11435/api",
                ),
            ),
        )
        val repository = OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })

        val connection = repository.testConnection()
        val models = repository.listModels()
        val chat = repository.chat(
            model = "qwen3.4b",
            messages = listOf(OllamaChatMessage("user", "Hi")),
            temperature = 0.4,
            timeoutSeconds = 10,
        ).toList()

        assertTrue(connection is OllamaResult.Failure)
        assertTrue((connection as OllamaResult.Failure).error is OllamaError.InvalidEndpoint)
        assertTrue(models is OllamaResult.Failure)
        assertTrue((models as OllamaResult.Failure).error is OllamaError.InvalidEndpoint)
        assertEquals(1, chat.size)
        assertTrue((chat.single() as ChatChunk.Error).error is OllamaError.InvalidEndpoint)
        verify(api, never()).version(any())
        verify(api, never()).tags(any())
        verify(api, never()).chatStream(any(), anyOrNull(), any())
        Unit
    }
}

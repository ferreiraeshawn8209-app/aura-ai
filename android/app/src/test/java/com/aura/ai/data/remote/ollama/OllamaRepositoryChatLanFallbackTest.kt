package com.aura.ai.data.remote.ollama

import com.aura.ai.data.settings.AiProvider
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import retrofit2.Call
import retrofit2.Response

class OllamaRepositoryChatLanFallbackTest {
    @Test
    fun reachableStandardServerWithNoModelsReturnsModelGuidanceInsteadOfOfflineError() = runBlocking {
        val api = mock<OllamaApi>()
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(
            flowOf(
                T1000Settings(
                    aiProvider = AiProvider.OLLAMA,
                    ollamaBaseUrl = "http://192.168.8.18:11435",
                    selectedModel = "qwen3:1.7b",
                ),
            ),
        )
        val auraHost = "http://192.168.8.18:11435"
        val standardHost = "http://192.168.8.18:11434"
        val auraStream = mock<Call<ResponseBody>>()
        whenever(auraStream.execute()).thenThrow(java.io.IOException("Connection refused"))
        whenever(api.chatStream(eq("$auraHost/api/chat"), anyOrNull(), any())).thenReturn(auraStream)
        whenever(api.version("$standardHost/api/version")).thenReturn(OllamaVersionResponse("0.13.0"))
        whenever(api.tags("$standardHost/api/tags")).thenReturn(OllamaTagsResponse(emptyList()))
        val standardStream = mock<Call<ResponseBody>>()
        whenever(standardStream.execute()).thenReturn(
            Response.error(
                404,
                """{"error":"model 'qwen3:1.7b' not found"}"""
                    .toResponseBody("application/json".toMediaType()),
            ),
        )
        whenever(api.chatStream(eq("$standardHost/api/chat"), anyOrNull(), any())).thenReturn(standardStream)

        val chunks = OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })
            .chat(
                model = "qwen3:1.7b",
                messages = listOf(OllamaChatMessage("user", "Hello")),
                temperature = 0.4,
                timeoutSeconds = 10,
            )
            .toList()

        val error = chunks.filterIsInstance<ChatChunk.Error>().single().error
        assertTrue(error is OllamaError.ModelNotFound)
        assertTrue(error.message.contains("Ollama > Settings > Model location"))
        assertTrue(error.message.contains("%USERPROFILE%\\.ollama\\models"))
        verify(settings).setBaseUrl(standardHost)
        verify(api).chatStream(eq("$standardHost/api/chat"), anyOrNull(), any())
        Unit
    }

    @Test
    fun hostedModelNotFoundUsesCloudGuidanceAndNeverProbesTheLocalServer() = runBlocking {
        val api = mock<OllamaApi>()
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(
            flowOf(
                T1000Settings(
                    aiProvider = AiProvider.OLLAMA_CLOUD,
                    ollamaCloudModel = "gemma4:31b",
                ),
            ),
        )
        whenever(settings.ollamaCloudApiKey()).thenReturn("test-key")
        val cloudHost = "https://ollama.com"
        val stream = mock<Call<ResponseBody>>()
        whenever(stream.execute()).thenReturn(
            Response.error(
                404,
                """{"error":"model 'gemma4:31b' not found"}"""
                    .toResponseBody("application/json".toMediaType()),
            ),
        )
        whenever(api.chatStream(eq("$cloudHost/api/chat"), eq("Bearer test-key"), any()))
            .thenReturn(stream)

        val chunks = OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })
            .chat(
                model = "gemma4:31b",
                messages = listOf(OllamaChatMessage("user", "Hello")),
                temperature = 0.4,
                timeoutSeconds = 10,
                hostedCloud = true,
            )
            .toList()

        val error = chunks.filterIsInstance<ChatChunk.Error>().single().error
        assertTrue(error is OllamaError.ModelNotFound)
        assertTrue(error.message.contains("Aura Settings > Ollama Gemma 4 Cloud"))
        assertFalse(error.message.contains("%USERPROFILE%"))
        verify(api, never()).version(any())
        verify(api, never()).tags(any())
        Unit
    }

    @Test
    fun chatUsesThePhoneReachablePcServerDirectly() = runBlocking {
        val api = mock<OllamaApi>()
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(
            flowOf(
                T1000Settings(
                    aiProvider = AiProvider.OLLAMA,
                    ollamaBaseUrl = "http://192.168.8.16:11435",
                    selectedModel = "qwen3:1.7b",
                ),
            ),
        )
        val host = "http://192.168.8.16:11435"
        val stream = mock<Call<ResponseBody>>()
        val ndjson = """
            {"model":"qwen3:1.7b","message":{"role":"assistant","content":"PC model replied"},"done":false}
            {"model":"qwen3:1.7b","done":true,"eval_count":3}
        """.trimIndent() + "\n"
        whenever(stream.execute()).thenReturn(
            Response.success(ndjson.toResponseBody("application/x-ndjson".toMediaType())),
        )
        whenever(api.chatStream(eq("$host/api/chat"), anyOrNull(), any())).thenReturn(stream)

        val chunks = OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })
            .chat(
                model = "qwen3:1.7b",
                messages = listOf(OllamaChatMessage("user", "Hello")),
                temperature = 0.4,
                timeoutSeconds = 10,
            )
            .toList()

        assertEquals("PC model replied", chunks.filterIsInstance<ChatChunk.Delta>().single().text)
        assertTrue(chunks.any { it is ChatChunk.Done })
        verify(api).chatStream(eq("$host/api/chat"), anyOrNull(), any())
        verify(settings, never()).setBaseUrl(any())
        Unit
    }

    @Test
    fun chatRetriesAuraPortWhenStandardPortIsOfflineAndPersistsTheWorkingRoute() = runBlocking {
        val api = mock<OllamaApi>()
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(
            flowOf(
                T1000Settings(
                    aiProvider = AiProvider.OLLAMA,
                    ollamaBaseUrl = "http://192.168.8.16:11434",
                ),
            ),
        )
        val standardHost = "http://192.168.8.16:11434"
        val auraHost = "http://192.168.8.16:11435"
        val standardStream = mock<Call<ResponseBody>>()
        whenever(standardStream.execute()).thenThrow(java.io.IOException("Failed to connect"))
        whenever(api.chatStream(eq("$standardHost/api/chat"), anyOrNull(), any())).thenReturn(standardStream)
        whenever(api.version("$auraHost/api/version")).thenReturn(OllamaVersionResponse("0.13.0"))
        whenever(api.tags("$auraHost/api/tags")).thenReturn(
            OllamaTagsResponse(listOf(OllamaModel("qwen3:1.7b"))),
        )
        val auraStream = mock<Call<ResponseBody>>()
        val ndjson = """
            {"model":"qwen3:1.7b","message":{"role":"assistant","content":"Hello"},"done":false}
            {"model":"qwen3:1.7b","done":true,"eval_count":1}
        """.trimIndent() + "\n"
        whenever(auraStream.execute()).thenReturn(
            Response.success(ndjson.toResponseBody("application/x-ndjson".toMediaType())),
        )
        whenever(api.chatStream(eq("$auraHost/api/chat"), anyOrNull(), any())).thenReturn(auraStream)

        val chunks = OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })
            .chat(
                model = "qwen3:1.7b",
                messages = listOf(OllamaChatMessage("user", "Hello")),
                temperature = 0.4,
                timeoutSeconds = 10,
            )
            .toList()

        assertEquals("Hello", chunks.filterIsInstance<ChatChunk.Delta>().single().text)
        assertTrue(chunks.any { it is ChatChunk.Done })
        verify(settings).setBaseUrl(auraHost)
        verify(api).chatStream(eq("$auraHost/api/chat"), anyOrNull(), any())
        Unit
    }

    @Test
    fun chatRetriesAuraPortWhenStandardServerDoesNotHaveTheSelectedModel() = runBlocking {
        val api = mock<OllamaApi>()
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
        val standardHost = "http://192.168.8.16:11434"
        val auraHost = "http://192.168.8.16:11435"
        val standardStream = mock<Call<ResponseBody>>()
        whenever(standardStream.execute()).thenReturn(
            Response.error(
                404,
                """{"error":"model 'qwen3:1.7b' not found"}"""
                    .toResponseBody("application/json".toMediaType()),
            ),
        )
        whenever(api.chatStream(eq("$standardHost/api/chat"), anyOrNull(), any())).thenReturn(standardStream)
        whenever(api.version("$auraHost/api/version")).thenReturn(OllamaVersionResponse("0.13.0"))
        whenever(api.tags("$auraHost/api/tags")).thenReturn(
            OllamaTagsResponse(listOf(OllamaModel("qwen3:1.7b"))),
        )
        val auraStream = mock<Call<ResponseBody>>()
        val ndjson = """
            {"model":"qwen3:1.7b","message":{"role":"assistant","content":"Recovered local model"},"done":false}
            {"model":"qwen3:1.7b","done":true,"eval_count":2}
        """.trimIndent() + "\n"
        whenever(auraStream.execute()).thenReturn(
            Response.success(ndjson.toResponseBody("application/x-ndjson".toMediaType())),
        )
        whenever(api.chatStream(eq("$auraHost/api/chat"), anyOrNull(), any())).thenReturn(auraStream)

        val chunks = OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })
            .chat(
                model = "qwen3:1.7b",
                messages = listOf(OllamaChatMessage("user", "Hello")),
                temperature = 0.4,
                timeoutSeconds = 10,
            )
            .toList()

        assertEquals("Recovered local model", chunks.filterIsInstance<ChatChunk.Delta>().single().text)
        assertTrue(chunks.any { it is ChatChunk.Done })
        verify(settings).setBaseUrl(auraHost)
        verify(api).chatStream(eq("$auraHost/api/chat"), anyOrNull(), any())
        Unit
    }

    @Test
    fun chatUsesAndPersistsLanHostWhenItHasTheSelectedModel() = runBlocking {
        val api = mock<OllamaApi>()
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(
            flowOf(
                T1000Settings(
                    aiProvider = AiProvider.OLLAMA,
                    ollamaBaseUrl = "http://127.0.0.1:11434",
                    ollamaLastLanBaseUrl = "http://192.168.8.44:11434",
                ),
            ),
        )
        val lanHost = "http://192.168.8.44:11434"
        whenever(api.version("$lanHost/api/version")).thenReturn(OllamaVersionResponse("0.13.0"))
        whenever(api.tags("$lanHost/api/tags")).thenReturn(
            OllamaTagsResponse(listOf(OllamaModel("qwen3:1.7b"))),
        )
        val stream = mock<Call<ResponseBody>>()
        val ndjson = """
            {"model":"qwen3:1.7b","message":{"role":"assistant","content":"OK"},"done":false}
            {"model":"qwen3:1.7b","done":true,"eval_count":1}
        """.trimIndent() + "\n"
        whenever(stream.execute()).thenReturn(
            Response.success(
                ndjson.toResponseBody("application/x-ndjson".toMediaType()),
            ),
        )
        whenever(api.chatStream(eq("$lanHost/api/chat"), anyOrNull(), any())).thenReturn(stream)

        val chunks = OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })
            .chat(
                model = "qwen3:1.7b",
                messages = listOf(OllamaChatMessage("user", "Reply OK")),
                temperature = 0.4,
                timeoutSeconds = 10,
            )
            .toList()

        assertEquals("OK", chunks.filterIsInstance<ChatChunk.Delta>().single().text)
        assertTrue(chunks.any { it is ChatChunk.Done })
        verify(settings).setBaseUrl(lanHost)
        verify(api).chatStream(eq("$lanHost/api/chat"), anyOrNull(), any())
        Unit
    }

    @Test
    fun chatDoesNotSwitchToLanWhenSelectedModelIsMissing() = runBlocking {
        val api = mock<OllamaApi>()
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(
            flowOf(
                T1000Settings(
                    aiProvider = AiProvider.OLLAMA,
                    ollamaBaseUrl = "http://127.0.0.1:11434",
                ),
            ),
        )
        val lanHost = T1000Settings.DEFAULT_OLLAMA_URL
        whenever(api.version("$lanHost/api/version")).thenReturn(OllamaVersionResponse("0.13.0"))
        whenever(api.tags("$lanHost/api/tags")).thenReturn(
            OllamaTagsResponse(listOf(OllamaModel("qwen3:4b-q4_K_M"))),
        )
        val primaryStream = mock<Call<ResponseBody>>()
        whenever(primaryStream.execute()).thenThrow(java.io.IOException("Connection refused"))
        whenever(
            api.chatStream(
                eq("http://127.0.0.1:11434/api/chat"),
                anyOrNull(),
                any(),
            ),
        ).thenReturn(primaryStream)

        val chunks = OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })
            .chat(
                model = "qwen3:1.7b",
                messages = listOf(OllamaChatMessage("user", "Reply OK")),
                temperature = 0.4,
                timeoutSeconds = 10,
            )
            .toList()

        assertEquals(1, chunks.size)
        assertTrue((chunks.single() as ChatChunk.Error).error is OllamaError.Unreachable)
        verify(settings, never()).setBaseUrl(lanHost)
        verify(api, never()).chatStream(eq("$lanHost/api/chat"), anyOrNull(), any())
        Unit
    }

    @Test
    fun chatFallsBackToAdbTunnelWhenPrivatePcRouteFailsAndTunnelHasTheSelectedModel() = runBlocking {
        val api = mock<OllamaApi>()
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(
            flowOf(
                T1000Settings(
                    aiProvider = AiProvider.OLLAMA,
                    ollamaBaseUrl = "http://192.168.8.16:11435",
                ),
            ),
        )
        val pcHost = "http://192.168.8.16:11435"
        val alternateHost = "http://192.168.8.16:11434"
        val tunnelHost = "http://127.0.0.1:11436"
        val pcStream = mock<Call<ResponseBody>>()
        whenever(pcStream.execute()).thenThrow(java.io.IOException("Failed to connect"))
        whenever(api.chatStream(eq("$pcHost/api/chat"), anyOrNull(), any())).thenReturn(pcStream)
        whenever(api.version("$alternateHost/api/version")).thenThrow(IllegalStateException("Connection refused"))
        whenever(api.version("$tunnelHost/api/version")).thenReturn(OllamaVersionResponse("0.13.0"))
        whenever(api.tags("$tunnelHost/api/tags")).thenReturn(
            OllamaTagsResponse(listOf(OllamaModel("qwen3:4b-q4_K_M"))),
        )
        val tunnelStream = mock<Call<ResponseBody>>()
        val ndjson = """
            {"model":"qwen3:4b-q4_K_M","message":{"role":"assistant","content":"OK"},"done":false}
            {"model":"qwen3:4b-q4_K_M","done":true,"eval_count":1}
        """.trimIndent() + "\n"
        whenever(tunnelStream.execute()).thenReturn(
            Response.success(ndjson.toResponseBody("application/x-ndjson".toMediaType())),
        )
        whenever(api.chatStream(eq("$tunnelHost/api/chat"), anyOrNull(), any())).thenReturn(tunnelStream)

        val chunks = OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })
            .chat(
                model = "qwen3:4b-q4_K_M",
                messages = listOf(OllamaChatMessage("user", "Reply OK")),
                temperature = 0.4,
                timeoutSeconds = 10,
            )
            .toList()

        assertEquals("OK", chunks.filterIsInstance<ChatChunk.Delta>().single().text)
        assertTrue(chunks.any { it is ChatChunk.Done })
        verify(settings).rememberOllamaLanBaseUrl(pcHost)
        verify(settings).setBaseUrl(tunnelHost)
        verify(api).chatStream(eq("$tunnelHost/api/chat"), anyOrNull(), any())
        Unit
    }

    @Test
    fun chatRecoversAnOldPhysicalPhoneEmulatorAddressToTheDefaultPcLanHost() = runBlocking {
        val api = mock<OllamaApi>()
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(
            flowOf(
                T1000Settings(
                    aiProvider = AiProvider.OLLAMA,
                    ollamaBaseUrl = "http://10.0.2.2:11434",
                    ollamaLastLanBaseUrl = "http://10.0.2.2:11434",
                ),
            ),
        )
        val lanHost = OllamaPhysicalDeviceAddressRecoveryPolicy.DEFAULT_LAN_OLLAMA_URL
        val lanStream = mock<Call<ResponseBody>>()
        val ndjson = """
            {"model":"qwen3:1.7b","message":{"role":"assistant","content":"PC LAN works"},"done":false}
            {"model":"qwen3:1.7b","done":true,"eval_count":2}
        """.trimIndent() + "\n"
        whenever(lanStream.execute()).thenReturn(
            Response.success(ndjson.toResponseBody("application/x-ndjson".toMediaType())),
        )
        whenever(api.chatStream(eq("$lanHost/api/chat"), anyOrNull(), any())).thenReturn(lanStream)

        val chunks = OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })
            .chat(
                model = "qwen3:1.7b",
                messages = listOf(OllamaChatMessage("user", "Hello")),
                temperature = 0.4,
                timeoutSeconds = 10,
            )
            .toList()

        assertEquals("PC LAN works", chunks.filterIsInstance<ChatChunk.Delta>().single().text)
        assertTrue(chunks.any { it is ChatChunk.Done })
        verify(settings).setBaseUrl(lanHost)
        verify(api).chatStream(eq("$lanHost/api/chat"), anyOrNull(), any())
        Unit
    }
}

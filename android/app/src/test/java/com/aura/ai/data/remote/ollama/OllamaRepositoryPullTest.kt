package com.aura.ai.data.remote.ollama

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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import retrofit2.Call
import retrofit2.Response

class OllamaRepositoryPullTest {
    @Test
    fun pullStreamsProgressAndRequiresASuccessTerminalEvent() = runBlocking<Unit> {
        val api = mock<OllamaApi>()
        val call = mock<Call<ResponseBody>>()
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(
            flowOf(T1000Settings(ollamaBaseUrl = "http://192.168.8.16:11434")),
        )
        whenever(api.pullStream(any(), any())).thenReturn(call)
        whenever(call.execute()).thenReturn(
            Response.success(
                """
                    {"status":"pulling manifest"}
                    {"status":"pulling model layer","digest":"sha256:test","total":2000000,"completed":1000000}
                    {"status":"success"}
                """.trimIndent().toResponseBody("application/x-ndjson".toMediaType()),
            ),
        )
        val repository = OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })

        val progress = repository.pullModel("qwen3:1.7b").toList()

        assertEquals(listOf("pulling manifest", "pulling model layer", "success"), progress.map { it.status })
        assertEquals(2_000_000L, progress[1].total)
        assertEquals(1_000_000L, progress[1].completed)
        verify(api).pullStream("http://192.168.8.16:11434/api/pull", OllamaPullRequest("qwen3:1.7b"))
    }

    @Test
    fun invalidModelNameIsRejectedBeforeThePcReceivesARequest() = runBlocking<Unit> {
        val api = mock<OllamaApi>()
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(flowOf(T1000Settings()))
        val repository = OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })

        val error = runCatching { repository.pullModel("http://not-a-model").toList() }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        verify(api, never()).pullStream(any(), any())
    }

    @Test
    fun serverErrorMessageIsReturnedToTheSettingsFlow() = runBlocking<Unit> {
        val api = mock<OllamaApi>()
        val call = mock<Call<ResponseBody>>()
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(flowOf(T1000Settings()))
        whenever(api.pullStream(any(), any())).thenReturn(call)
        whenever(call.execute()).thenReturn(
            Response.error(
                404,
                """{"error":"model not found"}""".toResponseBody("application/json".toMediaType()),
            ),
        )
        val repository = OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })

        val error = runCatching { repository.pullModel("missing:model").toList() }.exceptionOrNull()

        assertEquals("model not found", error?.message)
    }
}

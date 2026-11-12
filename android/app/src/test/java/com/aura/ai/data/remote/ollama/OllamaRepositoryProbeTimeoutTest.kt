package com.aura.ai.data.remote.ollama

import com.aura.ai.data.remote.ollama.OllamaModel
import com.aura.ai.data.remote.ollama.OllamaTagsResponse
import com.aura.ai.data.remote.ollama.OllamaVersionResponse
import com.aura.ai.data.remote.ollama.OllamaApi
import com.aura.ai.data.remote.ollama.OllamaChatRequest
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.ResponseBody
import retrofit2.Call
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class OllamaRepositoryProbeTimeoutTest {
    @Test
    fun connectionCheckReturnsAnActionableFailureWhenServerNeverResponds() = runBlocking {
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(flowOf(T1000Settings()))
        val repository = OllamaRepository(NeverRespondingOllamaApi(), settings, Json { ignoreUnknownKeys = true })

        val result = repository.testConnection()

        assertTrue(result is OllamaResult.Failure)
        val error = (result as OllamaResult.Failure).error
        assertTrue(error is OllamaError.ConnectionTimeout)
        assertTrue(error.message.contains("within 8s"))
    }

    @Test
    fun modelDiscoveryReturnsAnActionableFailureWhenServerNeverResponds() = runBlocking {
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(flowOf(T1000Settings()))
        val repository = OllamaRepository(NeverRespondingOllamaApi(), settings, Json { ignoreUnknownKeys = true })

        val result = repository.listModels()

        assertTrue(result is OllamaResult.Failure)
        val error = (result as OllamaResult.Failure).error
        assertTrue(error is OllamaError.ConnectionTimeout)
        assertTrue(error.message.contains("within 8s"))
    }

    private class NeverRespondingOllamaApi : OllamaApi {
        override suspend fun version(url: String): OllamaVersionResponse = awaitCancellation()

        override suspend fun tags(url: String): OllamaTagsResponse = awaitCancellation()

        override fun pullStream(url: String, body: OllamaPullRequest): Call<ResponseBody> =
            error("Model pull is not used by this test")

        override fun chatStream(
            url: String,
            authorization: String?,
            body: OllamaChatRequest,
        ): Call<ResponseBody> = error("Chat is not used by this test")
    }
}

package com.aura.ai.data.remote.ollama

import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import retrofit2.Call
import retrofit2.Response
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class OllamaRepositoryCancellationTest {
    @Test
    fun configuredTimeoutCancelsTheUnderlyingCall() = runBlocking {
        val enteredExecute = CountDownLatch(1)
        val callCancelled = CountDownLatch(1)
        val api = mock<OllamaApi>()
        val call = blockingCall(enteredExecute, callCancelled)
        whenever(api.chatStream(any(), anyOrNull(), any())).thenReturn(call)
        val repository = repository(api)

        val chunks = repository.chat(
            model = "qwen3.4b",
            messages = listOf(OllamaChatMessage("user", "Hi")),
            temperature = 0.4,
            timeoutSeconds = 1,
        ).toList()

        assertTrue(withContext(Dispatchers.IO) { enteredExecute.await(2, TimeUnit.SECONDS) })
        assertTrue(withContext(Dispatchers.IO) { callCancelled.await(2, TimeUnit.SECONDS) })
        assertTrue(chunks.last() is ChatChunk.Error)
        assertTrue((chunks.last() as ChatChunk.Error).error is OllamaError.Timeout)
    }

    @Test
    fun cancellingTheCollectorCancelsTheUnderlyingCall() = runBlocking {
        val enteredExecute = CountDownLatch(1)
        val callCancelled = CountDownLatch(1)
        val api = mock<OllamaApi>()
        val call = blockingCall(enteredExecute, callCancelled)
        whenever(api.chatStream(any(), anyOrNull(), any())).thenReturn(call)
        val collector = launch(Dispatchers.IO) {
            repository(api).chat(
                model = "qwen3.4b",
                messages = listOf(OllamaChatMessage("user", "Hi")),
                temperature = 0.4,
                timeoutSeconds = 15,
            ).collect { }
        }

        try {
            assertTrue(withContext(Dispatchers.IO) { enteredExecute.await(3, TimeUnit.SECONDS) })
            collector.cancel()
            assertTrue(withContext(Dispatchers.IO) { callCancelled.await(3, TimeUnit.SECONDS) })
            collector.join()
        } finally {
            collector.cancelAndJoin()
        }
    }

    @Test
    fun cancellingAModelPullCancelsTheUnderlyingCall() = runBlocking {
        val enteredExecute = CountDownLatch(1)
        val callCancelled = CountDownLatch(1)
        val api = mock<OllamaApi>()
        val call = blockingCall(enteredExecute, callCancelled)
        whenever(api.pullStream(any(), any())).thenReturn(call)
        val collector = launch(Dispatchers.IO) {
            repository(api).pullModel("qwen3:1.7b").collect { }
        }

        try {
            assertTrue(withContext(Dispatchers.IO) { enteredExecute.await(3, TimeUnit.SECONDS) })
            collector.cancel()
            assertTrue(withContext(Dispatchers.IO) { callCancelled.await(3, TimeUnit.SECONDS) })
            collector.join()
        } finally {
            collector.cancelAndJoin()
        }
    }

    @Test
    fun parsesTheStreamingNdjsonResponse() = runBlocking {
        val api = mock<OllamaApi>()
        val call = mock<Call<ResponseBody>>()
        val body = listOf(
            """{"message":{"role":"assistant","content":"Hello"},"done":false}""",
            """{"message":{"role":"assistant","content":" world"},"done":false}""",
            """{"done":true,"eval_count":2}""",
        ).joinToString("\n").toResponseBody("application/x-ndjson".toMediaType())
        whenever(api.chatStream(any(), anyOrNull(), any())).thenReturn(call)
        whenever(call.execute()).thenReturn(Response.success(body))

        val chunks = repository(api).chat(
            model = "qwen3:1.7b",
            messages = listOf(OllamaChatMessage("user", "Hi")),
            temperature = 0.4,
            timeoutSeconds = 15,
        ).toList()

        assertEquals(listOf("Hello", " world"), chunks.filterIsInstance<ChatChunk.Delta>().map { it.text })
        assertEquals(ChatChunk.Done(2), chunks.last())
        val request = argumentCaptor<OllamaChatRequest>()
        verify(api).chatStream(any(), anyOrNull(), request.capture())
        assertEquals(false, request.firstValue.think)
        assertEquals("0", request.firstValue.keepAlive)
    }

    @Test
    fun keepsLocalModelWarmOnlyWhenTheUserEnablesIt() = runBlocking {
        val api = mock<OllamaApi>()
        val call = mock<Call<ResponseBody>>()
        val body = """{"message":{"role":"assistant","content":"4"},"done":true}"""
            .toResponseBody("application/x-ndjson".toMediaType())
        whenever(api.chatStream(any(), anyOrNull(), any())).thenReturn(call)
        whenever(call.execute()).thenReturn(Response.success(body))

        repository(api, T1000Settings(ollamaModelKeptWarm = true)).chat(
            model = "qwen3:1.7b",
            messages = listOf(OllamaChatMessage("user", "2 + 2?")),
            temperature = 0.4,
            timeoutSeconds = 15,
        ).toList()

        val request = argumentCaptor<OllamaChatRequest>()
        verify(api).chatStream(any(), anyOrNull(), request.capture())
        assertEquals("10m", request.firstValue.keepAlive)
    }

    private fun repository(api: OllamaApi, configuration: T1000Settings = T1000Settings()): OllamaRepository {
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(flowOf(configuration))
        return OllamaRepository(api, settings, Json { ignoreUnknownKeys = true })
    }

    private fun blockingCall(
        enteredExecute: CountDownLatch,
        callCancelled: CountDownLatch,
    ): Call<ResponseBody> {
        val call = mock<Call<ResponseBody>>()
        val cancelled = AtomicBoolean(false)
        whenever(call.execute()).thenAnswer {
            enteredExecute.countDown()
            check(callCancelled.await(10, TimeUnit.SECONDS)) { "Call was not cancelled" }
            throw IOException("Canceled")
        }
        whenever(call.cancel()).thenAnswer {
            cancelled.set(true)
            callCancelled.countDown()
            Unit
        }
        whenever(call.isCanceled()).thenAnswer { cancelled.get() }
        return call
    }
}

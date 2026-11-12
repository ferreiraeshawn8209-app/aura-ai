package com.aura.ai.data.remote

import com.aura.ai.core.security.SecureStorage
import com.aura.ai.data.remote.ollama.ChatChunk
import com.aura.ai.data.remote.ollama.OllamaError
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.util.concurrent.atomic.AtomicReference
import java.net.SocketTimeoutException
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class CloudChatRepositoryTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun postsStreamingRequestAndEmitsEachServerSentDelta() = runBlocking {
        val captured = AtomicReference<Request>()
        val eventStream = listOf(
            "data: {\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"Hello\"}}]}",
            "",
            "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\" there\"}}]}",
            "",
            "data: [DONE]",
            "",
        ).joinToString("\n")
        val repository = repository(captured) { request ->
            response(request, "text/event-stream", eventStream)
        }

        val chunks = repository.chat(
            model = "test/model",
            messages = listOf("user" to "Hi"),
            temperature = 0.4,
            timeoutSeconds = 15,
        ).toList()

        assertEquals(listOf("Hello", " there"), chunks.filterIsInstance<ChatChunk.Delta>().map { it.text })
        assertTrue(chunks.last() is ChatChunk.Done)

        val request = captured.get()
        assertEquals("text/event-stream", request.header("Accept"))
        assertEquals("Bearer unit-test-key", request.header("Authorization"))
        val requestBody = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        val streamRequested = json.parseToJsonElement(requestBody).jsonObject
            .getValue("stream").jsonPrimitive.boolean
        assertTrue(streamRequested)
    }

    @Test
    fun acceptsCompatibleProviderJsonResponseWhenStreamingIsUnavailable() = runBlocking {
        val captured = AtomicReference<Request>()
        val responseBody = """{"choices":[{"message":{"role":"assistant","content":"Full answer"}}]}"""
        val repository = repository(captured) { request ->
            response(request, "application/json", responseBody)
        }

        val chunks = repository.chat(
            model = "test/model",
            messages = listOf("user" to "Hi"),
            temperature = 0.4,
            timeoutSeconds = 15,
        ).toList()

        assertEquals(listOf("Full answer"), chunks.filterIsInstance<ChatChunk.Delta>().map { it.text })
        assertTrue(chunks.last() is ChatChunk.Done)
    }

    @Test
    fun includesRequestedTokenLimitForShortConnectionProbe() = runBlocking {
        val captured = AtomicReference<Request>()
        val repository = repository(captured) { request ->
            response(request, "application/json", """{"choices":[{"message":{"content":"OK"}}]}""")
        }

        repository.testConnection(model = "test/model", timeoutSeconds = 15).toList()

        val requestBody = Buffer().also { captured.get().body!!.writeTo(it) }.readUtf8()
        assertEquals(8, json.parseToJsonElement(requestBody).jsonObject.getValue("max_tokens").jsonPrimitive.content.toInt())
    }

    @Test
    fun listsModelsFromConfiguredEndpointUsingTheUncommittedKey() = runBlocking {
        val captured = AtomicReference<Request>()
        val repository = repository(captured) { request ->
            response(
                request,
                "application/json",
                """{"data":[{"id":"qwen/qwen3-4b","name":"Qwen 3 4B"}]}""",
            )
        }

        val models = repository.listModels("https://openrouter.ai/api/v1", "draft-key")

        assertEquals("/api/v1/models", captured.get().url.encodedPath)
        assertEquals("Bearer draft-key", captured.get().header("Authorization"))
        assertEquals(listOf(CloudModelOption("qwen/qwen3-4b", "Qwen 3 4B")), models)
    }

    @Test
    fun addsVersionPathForCompatibleProvidersWithoutItInTheirBaseUrl() = runBlocking {
        val captured = AtomicReference<Request>()
        val repository = repository(captured) { request ->
            response(request, "application/json", """{"data":[]}""")
        }

        repository.listModels("https://provider.example", "draft-key")

        assertEquals("/v1/models", captured.get().url.encodedPath)
    }

    @Test
    fun cancellingModelDiscoveryCancelsUnderlyingOkHttpCall() = runBlocking {
        val requestEntered = CountDownLatch(1)
        val callCancelled = CountDownLatch(1)
        val capturedCall = AtomicReference<okhttp3.Call>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val call = chain.call()
                capturedCall.set(call)
                requestEntered.countDown()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (!call.isCanceled() && System.nanoTime() < deadline) Thread.sleep(10)
                if (call.isCanceled()) callCancelled.countDown()
                throw IOException("Test request stopped")
            }
            .build()
        val repository = repository(AtomicReference(), client) { error("The interceptor should handle this request") }
        val collector = launch(Dispatchers.IO) {
            repository.listModels("https://provider.example/v1", "draft-key")
        }

        try {
            assertTrue(withContext(Dispatchers.IO) { requestEntered.await(5, TimeUnit.SECONDS) })
            collector.cancel()
            assertTrue(withContext(Dispatchers.IO) { callCancelled.await(5, TimeUnit.SECONDS) })
            collector.join()
            assertTrue(capturedCall.get().isCanceled())
        } finally {
            collector.cancelAndJoin()
            capturedCall.get()?.cancel()
        }
    }

    @Test
    fun reportsOkHttpSocketTimeoutAsConfiguredCloudTimeout() = runBlocking {
        val captured = AtomicReference<Request>()
        val repository = repository(captured) { throw SocketTimeoutException("timeout") }

        val chunks = repository.chat(
            model = "test/model",
            messages = listOf("user" to "Hi"),
            temperature = 0.4,
            timeoutSeconds = 15,
        ).toList()

        val error = chunks.filterIsInstance<ChatChunk.Error>().single().error
        assertTrue(error is OllamaError.Timeout)
        assertTrue(error.message.contains("15s"))
    }

    @Test
    fun redactsApiKeyIfCompatibleProviderEchoesItInAnErrorBody() = runBlocking {
        val captured = AtomicReference<Request>()
        val repository = repository(captured) { request ->
            response(
                request,
                "application/json",
                """{"error":"Rejected Bearer unit-test-key"}""",
            ).newBuilder().code(401).message("Unauthorized").build()
        }

        val error = repository.chat(
            model = "test/model",
            messages = listOf("user" to "Hi"),
            temperature = 0.4,
            timeoutSeconds = 15,
        ).toList().filterIsInstance<ChatChunk.Error>().single().error

        assertFalse(error.message.contains("unit-test-key"))
        assertTrue(error.message.contains("[redacted]"))
    }

    @Test
    fun cancellingStreamCancelsUnderlyingOkHttpCall() = runBlocking {
        val requestEntered = CountDownLatch(1)
        val callCancelled = CountDownLatch(1)
        val capturedCall = AtomicReference<okhttp3.Call>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val call = chain.call()
                capturedCall.set(call)
                requestEntered.countDown()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (!call.isCanceled() && System.nanoTime() < deadline) Thread.sleep(10)
                if (call.isCanceled()) callCancelled.countDown()
                throw IOException("Test request stopped")
            }
            .build()
        val repository = repository(AtomicReference(), client) { error("The interceptor should handle this request") }
        val collector = launch(Dispatchers.IO) {
            repository.chat(
                model = "test/model",
                messages = listOf("user" to "Hi"),
                temperature = 0.4,
                timeoutSeconds = 15,
            ).collect { }
        }

        try {
            assertTrue(withContext(Dispatchers.IO) { requestEntered.await(5, TimeUnit.SECONDS) })
            collector.cancel()
            assertTrue(withContext(Dispatchers.IO) { callCancelled.await(5, TimeUnit.SECONDS) })
            collector.join()
            assertTrue(capturedCall.get().isCanceled())
        } finally {
            collector.cancelAndJoin()
            capturedCall.get()?.cancel()
        }
    }

    private fun repository(
        captured: AtomicReference<Request>,
        clientOverride: OkHttpClient? = null,
        buildResponse: (Request) -> Response,
    ): CloudChatRepository {
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(flowOf(T1000Settings(cloudBaseUrl = "https://provider.example/v1")))
        val secureStorage = mock<SecureStorage>()
        whenever(secureStorage.getSecret(SettingsRepository.CLOUD_API_KEY)).thenReturn("unit-test-key")
        val client = clientOverride ?: OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                captured.set(request)
                buildResponse(request)
            }
            .build()
        return CloudChatRepository(client, settings, secureStorage, json)
    }

    private fun response(request: Request, contentType: String, body: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", "$contentType; charset=utf-8")
            .body(body.toResponseBody(contentType.toMediaType()))
            .build()
}

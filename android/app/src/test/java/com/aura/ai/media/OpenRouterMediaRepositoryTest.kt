package com.aura.ai.media

import android.content.Context
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import okio.Buffer
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class OpenRouterMediaRepositoryTest {
    @Test
    fun videoPayloadIncludesPublicFirstFrameInOpenRouterSchema() {
        val payload = kotlinx.serialization.json.Json.parseToJsonElement(
            buildVideoRequestPayload(
                kotlinx.serialization.json.Json,
                "Slow cinematic push-in",
                "google/veo-3.1-lite",
                6,
                "https://images.example.com/start.png",
            ),
        ).jsonObject

        assertEquals("6", payload["duration"]?.jsonPrimitive?.content)
        val frame = payload["frame_images"]?.jsonArray?.single()?.jsonObject
        assertEquals("image_url", frame?.get("type")?.jsonPrimitive?.content)
        assertEquals("https://images.example.com/start.png", frame?.get("image_url")?.jsonObject?.get("url")?.jsonPrimitive?.content)
        assertEquals("first_frame", frame?.get("frame_type")?.jsonPrimitive?.content)
    }

    @Test
    fun videoPayloadOmitsFramesForTextToVideo() {
        val payload = kotlinx.serialization.json.Json.parseToJsonElement(
            buildVideoRequestPayload(kotlinx.serialization.json.Json, "Sunset timelapse", "google/veo-3.1-lite", 4, null),
        ).jsonObject

        assertNull(payload["frame_images"])
    }

    @Test
    fun imageToVideoOnlyAcceptsPublicHttpsImageUrls() {
        assertEquals("https://images.example.com/start.png", normalizePublicImageUrl(" https://images.example.com/start.png "))
        listOf("http://images.example.com/start.png", "https://localhost/start.png", "https://192.168.1.10/start.png", "file:///start.png")
            .forEach { value ->
                val failure = runCatching { normalizePublicImageUrl(value) }.exceptionOrNull()
                assertTrue("Expected rejection for $value", failure is IllegalArgumentException)
            }
    }

    @Test
    fun generateImageSavesProviderBytesAndUsesReturnedRasterType(): Unit = runBlocking {
        val directory = Files.createTempDirectory("aura-media-test").toFile()
        val imageBytes = byteArrayOf(1, 2, 3, 4)
        val encoded = Base64.getEncoder().encodeToString(imageBytes)
        val repository = repository(directory) { chain ->
            val request = chain.request()
            assertEquals("/api/v1/images", request.url.encodedPath)
            response(request, """{"data":[{"b64_json":"$encoded","media_type":"image/webp"}]}""")
        }

        val result = repository.generateImage("A blue flower")

        assertTrue("image generation failed: ${result.exceptionOrNull()}", result.isSuccess)
        val asset = result.getOrThrow()
        assertTrue(asset.fileName.endsWith(".webp"))
        assertArrayEquals(imageBytes, File(asset.path).readBytes())
        directory.deleteRecursively()
    }

    @Test
    fun generateImageRejectsUnsupportedVectorFormatInsteadOfSavingItAsPng(): Unit = runBlocking {
        val directory = Files.createTempDirectory("aura-media-test").toFile()
        val encoded = Base64.getEncoder().encodeToString("<svg/>".toByteArray())
        val repository = repository(directory) { chain ->
            response(chain.request(), """{"data":[{"b64_json":"$encoded","media_type":"image/svg+xml"}]}""")
        }

        val result = repository.generateImage("A blue flower")

        assertTrue("expected unsupported image failure, got $result", result.isFailure)
        assertTrue("unexpected error: ${result.exceptionOrNull()}", result.exceptionOrNull()?.message.orEmpty().contains("PNG, JPEG, and WebP"))
        assertTrue(directory.listFiles().orEmpty().isEmpty())
        directory.deleteRecursively()
    }

    @Test
    fun generateVideoSubmitsPollsDownloadsAndSavesTheCompletedClip(): Unit = runBlocking {
        val directory = Files.createTempDirectory("aura-video-test").toFile()
        val videoBytes = byteArrayOf(0, 0, 0, 24, 102, 116, 121, 112, 109, 112, 52)
        val requests = mutableListOf<String>()
        val repository = videoRepository(directory) { chain ->
            val request = chain.request()
            val route = "${request.method} ${request.url.encodedPath}"
            requests += route
            when (route) {
                "POST /api/v1/videos" -> {
                    val payload = Buffer().also { request.body?.writeTo(it) }.readUtf8()
                    assertTrue(payload.contains("\"model\":\"google/veo-3.1-lite\""))
                    assertTrue(payload.contains("\"duration\":4"))
                    jsonResponse(request, 202, """{"id":"job-test","status":"pending"}""")
                }
                "GET /api/v1/videos/job-test" -> jsonResponse(
                    request,
                    200,
                    """{"id":"job-test","status":"completed"}""",
                )
                "GET /api/v1/videos/job-test/content" -> binaryResponse(request, videoBytes)
                else -> error("Unexpected OpenRouter video request: $route")
            }
        }

        val result = repository.generateVideo("A short sunrise", durationSeconds = 4)

        assertTrue("video generation failed: ${result.exceptionOrNull()}", result.isSuccess)
        val asset = result.getOrThrow()
        assertEquals("video", asset.kind)
        assertTrue(asset.fileName.endsWith(".mp4"))
        assertArrayEquals(videoBytes, File(asset.path).readBytes())
        assertEquals(
            listOf(
                "POST /api/v1/videos",
                "GET /api/v1/videos/job-test",
                "GET /api/v1/videos/job-test/content",
            ),
            requests,
        )
        directory.deleteRecursively()
    }

    @Test
    fun generateVideoRetriesTemporaryStatusFailureOnSameJobWithoutResubmitting(): Unit = runBlocking {
        val directory = Files.createTempDirectory("aura-video-retry-test").toFile()
        val videoBytes = byteArrayOf(0, 0, 0, 24, 102, 116, 121, 112, 109, 112, 52)
        val requests = mutableListOf<String>()
        var statusChecks = 0
        val repository = videoRepository(directory) { chain ->
            val request = chain.request()
            val route = "${request.method} ${request.url.encodedPath}"
            requests += route
            when (route) {
                "POST /api/v1/videos" -> jsonResponse(request, 202, """{"id":"job-retry","status":"pending"}""")
                "GET /api/v1/videos/job-retry" -> {
                    statusChecks += 1
                    if (statusChecks == 1) {
                        jsonResponse(request, 503, """{"error":"temporarily unavailable"}""")
                    } else {
                        jsonResponse(request, 200, """{"id":"job-retry","status":"completed"}""")
                    }
                }
                "GET /api/v1/videos/job-retry/content" -> binaryResponse(request, videoBytes)
                else -> error("Unexpected OpenRouter video request: $route")
            }
        }

        val result = repository.generateVideo("A short sunrise", durationSeconds = 4)

        assertTrue("video generation failed: ${result.exceptionOrNull()}", result.isSuccess)
        assertArrayEquals(videoBytes, File(result.getOrThrow().path).readBytes())
        assertEquals(2, statusChecks)
        assertEquals(1, requests.count { it == "POST /api/v1/videos" })
        assertEquals(
            listOf(
                "POST /api/v1/videos",
                "GET /api/v1/videos/job-retry",
                "GET /api/v1/videos/job-retry",
                "GET /api/v1/videos/job-retry/content",
            ),
            requests,
        )
        directory.deleteRecursively()
    }

    @Test
    fun videoStatusPollingRetriesOnlyTemporaryFailures() {
        assertTrue(VideoStatusPollingPolicy.shouldRetry(IOException("connection reset")))
        listOf(408, 425, 429, 500, 503, 599).forEach { code ->
            assertTrue("HTTP $code should be retried", VideoStatusPollingPolicy.shouldRetry(OpenRouterHttpException(code, "temporary")))
        }
        listOf(400, 401, 403, 404).forEach { code ->
            assertFalse("HTTP $code should not be retried", VideoStatusPollingPolicy.shouldRetry(OpenRouterHttpException(code, "permanent")))
        }
        assertFalse(VideoStatusPollingPolicy.shouldRetry(IllegalStateException("malformed status JSON")))
    }

    @Test
    fun cancellationCancelsTheInFlightOkHttpCallAndPropagates(): Unit = runBlocking {
        val directory = Files.createTempDirectory("aura-media-test").toFile()
        val requestStarted = CountDownLatch(1)
        val callCancelled = CountDownLatch(1)
        val result = AtomicReference<Result<GeneratedMediaAsset>?>(null)
        val repository = repository(directory) { chain ->
            val call = chain.call()
            requestStarted.countDown()
            while (!call.isCanceled()) Thread.sleep(10)
            callCancelled.countDown()
            throw IOException("Call cancelled")
        }
        val job = launch(Dispatchers.IO) { result.set(repository.generateImage("A blue flower")) }

        assertTrue("request did not start: ${result.get()?.exceptionOrNull()}", requestStarted.await(5, TimeUnit.SECONDS))
        job.cancelAndJoin()

        assertFalse(job.isActive)
        assertTrue("OkHttp call was not cancelled", callCancelled.await(5, TimeUnit.SECONDS))
        assertTrue(directory.listFiles().orEmpty().isEmpty())
        directory.deleteRecursively()
    }

    private fun repository(
        directory: File,
        respond: (Interceptor.Chain) -> Response,
    ): OpenRouterMediaRepository {
        val context = mock<Context>()
        whenever(context.filesDir).thenReturn(directory)
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(flowOf(T1000Settings(cloudBaseUrl = "https://openrouter.ai/api/v1")))
        whenever(settings.cloudApiKey()).thenReturn("unit-test-key")
        val client = OkHttpClient.Builder()
            .addInterceptor { chain -> respond(chain) }
            .build()
        return OpenRouterMediaRepository(context, settings, client, kotlinx.serialization.json.Json)
    }

    private fun videoRepository(
        directory: File,
        respond: (Interceptor.Chain) -> Response,
    ): OpenRouterMediaRepository {
        val context = mock<Context>()
        whenever(context.filesDir).thenReturn(directory)
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(flowOf(T1000Settings(cloudBaseUrl = "https://openrouter.ai/api/v1")))
        whenever(settings.cloudApiKey()).thenReturn("unit-test-key")
        val client = OkHttpClient.Builder()
            .addInterceptor { chain -> respond(chain) }
            .build()
        return OpenRouterMediaRepository(context, settings, client, kotlinx.serialization.json.Json).apply {
            videoPollIntervalMs = 1L
        }
    }

    private fun jsonResponse(request: okhttp3.Request, code: Int, body: String) = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code == 202) "Accepted" else "OK")
        .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
        .build()

    private fun binaryResponse(request: okhttp3.Request, body: ByteArray) = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body(body.toResponseBody("video/mp4".toMediaType()))
        .build()

    private fun response(request: okhttp3.Request, body: String) = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
        .build()
}

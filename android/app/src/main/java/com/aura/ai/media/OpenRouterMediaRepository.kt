package com.aura.ai.media

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class GeneratedMediaAsset(
    val fileName: String,
    val path: String,
    val kind: String,
    val prompt: String,
    val createdAt: Long,
)

@Singleton
class OpenRouterMediaRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: com.aura.ai.data.settings.SettingsRepository,
    private val client: OkHttpClient,
    private val json: Json,
) {
    /** Internal seam keeps polling behavior covered without making unit tests wait 30 seconds. */
    internal var videoPollIntervalMs: Long = VIDEO_POLL_MS

    suspend fun generateImage(prompt: String, model: String = DEFAULT_IMAGE_MODEL): Result<GeneratedMediaAsset> = withContext(Dispatchers.IO) {
        resultUnlessCancelled {
            require(prompt.isNotBlank()) { "Describe the image first." }
            val (base, key) = openRouterConnection()
            val payload = json.encodeToString(buildJsonObject {
                put("model", JsonPrimitive(model))
                put("prompt", JsonPrimitive(prompt.trim()))
            })
            val root = request(base.newBuilder().addPathSegment("images").build(), key, "POST", payload).use { handle ->
                val body = handle.response.body ?: error("OpenRouter returned an empty image response.")
                json.parseToJsonElement(body.string()).jsonObject
            }
            val firstImage = root["data"]?.jsonArray?.firstOrNull()?.jsonObject
                ?: error("OpenRouter returned no image. Try another image prompt or model.")
            val encoded = firstImage["b64_json"]?.jsonPrimitive?.contentOrNull
                ?: error("OpenRouter returned an unsupported image format.")
            val mediaType = firstImage["media_type"]?.jsonPrimitive?.contentOrNull
            val extension = when (mediaType) {
                null, "image/png" -> "png"
                "image/jpeg" -> "jpg"
                "image/webp" -> "webp"
                else -> error("OpenRouter returned $mediaType; T1000 can currently save PNG, JPEG, and WebP images.")
            }
            val bytes = Base64.getDecoder().decode(encoded)
            require(bytes.size <= MAX_IMAGE_BYTES) { "Generated image is too large to save on this phone." }
            currentCoroutineContext().ensureActive()
            save("image", prompt, extension) { it.write(bytes) }
        }
    }

    suspend fun generateVideo(
        prompt: String,
        model: String = DEFAULT_VIDEO_MODEL,
        durationSeconds: Int = 4,
        firstFrameImageUrl: String? = null,
    ): Result<GeneratedMediaAsset> = withContext(Dispatchers.IO) {
        resultUnlessCancelled {
            require(prompt.isNotBlank()) { "Describe the video first." }
            require(durationSeconds in SUPPORTED_VIDEO_DURATIONS) { "Choose a 4-, 6-, or 8-second clip." }
            val frameUrl = normalizePublicImageUrl(firstFrameImageUrl)
            val (base, key) = openRouterConnection()
            val payload = buildVideoRequestPayload(json, prompt, model, durationSeconds, frameUrl)
            val submitJson = request(base.newBuilder().addPathSegment("videos").build(), key, "POST", payload).use { handle ->
                val body = handle.response.body ?: error("OpenRouter returned an empty video submission response.")
                json.parseToJsonElement(body.string()).jsonObject
            }
            val jobId = submitJson["id"]?.jsonPrimitive?.contentOrNull ?: error("OpenRouter did not return a video job ID.")
            val deadline = System.currentTimeMillis() + VIDEO_TIMEOUT_MS
            var completed = false
            var failure: String? = null
            while (System.currentTimeMillis() < deadline) {
                delay(videoPollIntervalMs)
                val statusUrl = base.newBuilder().addPathSegment("videos").addPathSegment(jobId).build()
                val statusJson = try {
                    request(statusUrl, key, "GET").use { handle ->
                        val body = handle.response.body ?: throw IOException("OpenRouter returned an empty video status response.")
                        json.parseToJsonElement(body.string()).jsonObject
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (pollFailure: Exception) {
                    currentCoroutineContext().ensureActive()
                    if (VideoStatusPollingPolicy.shouldRetry(pollFailure)) continue
                    throw pollFailure
                }
                when (statusJson["status"]?.jsonPrimitive?.contentOrNull?.lowercase()) {
                    "completed" -> { completed = true; break }
                    "failed", "cancelled", "expired" -> {
                        failure = statusJson["error"]?.jsonPrimitive?.contentOrNull ?: "The video provider could not complete this request."
                        break
                    }
                }
            }
            if (!completed) error(failure ?: "Video generation timed out before it finished. Try again later.")
            currentCoroutineContext().ensureActive()
            val contentUrl = base.newBuilder().addPathSegment("videos").addPathSegment(jobId).addPathSegment("content").build()
            request(contentUrl, key, "GET").use { handle ->
                save("video", prompt, "mp4") { output ->
                    val body = handle.response.body ?: error("OpenRouter returned an empty video download.")
                    body.byteStream().use { input ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= MAX_VIDEO_BYTES) { "Generated video is too large to save on this phone." }
                            output.write(buffer, 0, count)
                        }
                    }
                }
            }
        }
    }

    suspend fun listAssets(): List<GeneratedMediaAsset> = withContext(Dispatchers.IO) {
        mediaDirectory().listFiles()
            .orEmpty()
            .filter { it.isFile && it.extension in setOf("png", "jpg", "webp", "mp4") }
            .sortedByDescending(File::lastModified)
            .map { file ->
                val metadata = File(file.parentFile, "${file.nameWithoutExtension}.json")
                val data = runCatching { json.parseToJsonElement(metadata.readText()).jsonObject }.getOrNull()
                GeneratedMediaAsset(
                    fileName = file.name,
                    path = file.absolutePath,
                    kind = data?.get("kind")?.jsonPrimitive?.contentOrNull ?: if (file.extension == "mp4") "video" else "image",
                    prompt = data?.get("prompt")?.jsonPrimitive?.contentOrNull.orEmpty(),
                    createdAt = file.lastModified(),
                )
            }
    }

    private suspend fun openRouterConnection(): Pair<HttpUrl, String> {
        val config = settings.settings.first()
        val configuredUrl = config.cloudBaseUrl.toHttpUrlOrNull()
            ?: error("Set the cloud provider URL to https://openrouter.ai/api/v1 in Settings to create images or videos.")
        require(configuredUrl.host.equals("openrouter.ai", ignoreCase = true)) {
            "Image and video creation currently use OpenRouter. Set the provider URL to https://openrouter.ai/api/v1 in Settings."
        }
        val key = settings.cloudApiKey()?.takeIf(String::isNotBlank)
            ?: error("Add your OpenRouter API key in Settings before creating media.")
        return "https://openrouter.ai/api/v1/".toHttpUrl() to key
    }

    @OptIn(InternalCoroutinesApi::class)
    private suspend fun request(url: HttpUrl, key: String, method: String, body: String? = null): CancellableResponse {
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $key")
            .header("Accept", "*/*")
            .header("User-Agent", "Aura-T1000")
        val request = if (method == "GET") builder.get().build() else
            builder.header("Content-Type", "application/json")
                .method(method, body.orEmpty().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
        val call = client.newCall(request)
        val cancellationRegistration = currentCoroutineContext().job.invokeOnCompletion(
            onCancelling = true,
            invokeImmediately = true,
        ) { cause ->
            if (cause is CancellationException) call.cancel()
        }
        val response = try {
            call.execute()
        } catch (failure: Exception) {
            cancellationRegistration.dispose()
            currentCoroutineContext().ensureActive()
            throw failure
        }
        if (!response.isSuccessful) {
            val message = try {
                runCatching {
                    val responseText = response.body?.string().orEmpty()
                    json.parseToJsonElement(responseText).jsonObject["error"]?.jsonPrimitive?.contentOrNull
                }.getOrNull().orEmpty()
            } finally {
                response.close()
                cancellationRegistration.dispose()
            }
            throw OpenRouterHttpException(
                response.code,
                "OpenRouter returned HTTP ${response.code}${if (message.isBlank()) ". Check the selected model and account credits." else ": $message"}",
            )
        }
        return CancellableResponse(response, cancellationRegistration)
    }

    private fun save(kind: String, prompt: String, extension: String, write: (FileOutputStream) -> Unit): GeneratedMediaAsset {
        val id = "${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(8)}"
        val file = File(mediaDirectory(), "$kind-$id.$extension")
        runCatching {
            FileOutputStream(file).use(write)
            val metadata = json.encodeToString(buildJsonObject {
                put("kind", JsonPrimitive(kind))
                put("prompt", JsonPrimitive(prompt))
            })
            File(file.parentFile, "$kind-$id.json").writeText(metadata)
        }.onFailure {
            file.delete()
            throw it
        }
        return GeneratedMediaAsset(file.name, file.absolutePath, kind, prompt, file.lastModified())
    }

    private fun mediaDirectory() = File(context.filesDir, MEDIA_DIRECTORY).apply { mkdirs() }

    private suspend fun <T> resultUnlessCancelled(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    private class CancellableResponse(
        val response: okhttp3.Response,
        private val cancellationRegistration: DisposableHandle,
    ) : java.io.Closeable {
        override fun close() {
            try {
                response.close()
            } finally {
                cancellationRegistration.dispose()
            }
        }
    }

    private companion object {
        const val MEDIA_DIRECTORY = "generated_media"
        const val DEFAULT_IMAGE_MODEL = "google/gemini-3.1-flash-lite-image"
        const val DEFAULT_VIDEO_MODEL = "google/veo-3.1-lite"
        const val MAX_IMAGE_BYTES = 30 * 1024 * 1024
        const val MAX_VIDEO_BYTES = 250L * 1024L * 1024L
        const val VIDEO_TIMEOUT_MS = 12 * 60 * 1000L
        const val VIDEO_POLL_MS = 30_000L
        val SUPPORTED_VIDEO_DURATIONS = setOf(4, 6, 8)
    }
}

internal class OpenRouterHttpException(
    val statusCode: Int,
    message: String,
) : IllegalStateException(message)

/** Retry only transient failures while checking an already-submitted video job. */
internal object VideoStatusPollingPolicy {
    fun shouldRetry(failure: Exception): Boolean = when (failure) {
        is OpenRouterHttpException -> failure.statusCode == 408 ||
            failure.statusCode == 425 ||
            failure.statusCode == 429 ||
            failure.statusCode in 500..599
        is IOException -> true
        else -> false
    }
}

internal fun normalizePublicImageUrl(value: String?): String? {
    if (value.isNullOrBlank()) return null
    val url = value.trim().toHttpUrlOrNull()
        ?: throw IllegalArgumentException("Use a public, directly accessible HTTPS image link.")
    val host = url.host.lowercase()
    require(url.isHttps && url.username.isEmpty() && url.password.isEmpty()) {
        "Use a public, directly accessible HTTPS image link without a username or password."
    }
    require(host.contains('.') && !host.endsWith(".local") && !host.endsWith(".localhost") &&
        host != "localhost" && !host.matches(Regex("[0-9.]+")) && !host.contains(':')) {
        "Use a public internet image link, not a local device or network address."
    }
    return url.toString()
}

internal fun buildVideoRequestPayload(
    json: Json,
    prompt: String,
    model: String,
    durationSeconds: Int,
    firstFrameImageUrl: String?,
): String = json.encodeToString(buildJsonObject {
    put("model", JsonPrimitive(model))
    put("prompt", JsonPrimitive(prompt.trim()))
    put("duration", JsonPrimitive(durationSeconds))
    put("resolution", JsonPrimitive("720p"))
    put("aspect_ratio", JsonPrimitive("16:9"))
    put("generate_audio", JsonPrimitive(false))
    firstFrameImageUrl?.let { imageUrl ->
        put("frame_images", buildJsonArray {
            add(buildJsonObject {
                put("type", JsonPrimitive("image_url"))
                put("image_url", buildJsonObject { put("url", JsonPrimitive(imageUrl)) })
                put("frame_type", JsonPrimitive("first_frame"))
            })
        })
    }
})

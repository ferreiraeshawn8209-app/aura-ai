package com.aura.ai.data.remote

import com.aura.ai.core.security.SecureStorage
import com.aura.ai.data.remote.ollama.ChatChunk
import com.aura.ai.data.remote.ollama.OllamaError
import com.aura.ai.data.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.job
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Sends chat completions to services that implement the OpenAI chat API. */
@Singleton
class CloudChatRepository @Inject constructor(
    private val client: OkHttpClient,
    private val settings: SettingsRepository,
    private val secureStorage: SecureStorage,
    private val json: Json,
) {
    /** Loads available models from an OpenAI-compatible provider after the user asks to browse. */
    @OptIn(InternalCoroutinesApi::class)
    suspend fun listModels(baseUrl: String, apiKey: String, timeoutSeconds: Int = 30): List<CloudModelOption> =
        withContext(Dispatchers.IO) {
            require(apiKey.isNotBlank()) { "Enter an API key before browsing models." }
            val configuredUrl = baseUrl.trim().trimEnd('/')
            require(configuredUrl.startsWith("https://", ignoreCase = true)) {
                "Use a secure HTTPS provider base URL."
            }
            val base = configuredUrl.toHttpUrlOrNull()
                ?: throw IllegalArgumentException("The configured provider base URL is invalid.")
            val modelsUrlBuilder = base.newBuilder()
            if (!base.encodedPath.trimEnd('/').endsWith("/v1", ignoreCase = true)) {
                modelsUrlBuilder.addPathSegment("v1")
            }
            val modelsUrl = modelsUrlBuilder.addPathSegment("models").build()
            val request = Request.Builder()
                .url(modelsUrl)
                .header("Authorization", "Bearer $apiKey")
                .header("Accept", "application/json")
                .get()
                .build()
            val timeout = timeoutSeconds.coerceIn(5, 60)
            val call = client.newBuilder()
                .callTimeout(timeout.toLong(), TimeUnit.SECONDS)
                .readTimeout(timeout.toLong(), TimeUnit.SECONDS)
                .build()
                .newCall(request)
            val cancellationRegistration = currentCoroutineContext().job.invokeOnCompletion(
                onCancelling = true,
                invokeImmediately = true,
            ) { cause ->
                if (cause is CancellationException) call.cancel()
            }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val details = when (response.code) {
                            401 -> "The provider rejected this API key."
                            403 -> "This API key cannot access the model list."
                            404 -> "This provider does not expose a model list at the configured URL. Enter a model ID manually."
                            else -> "The provider returned HTTP ${response.code}."
                        }
                        throw IllegalStateException(details)
                    }
                    val payload = response.body?.string()
                        ?: throw IllegalStateException("The provider returned an empty model list.")
                    try {
                        CloudModelCatalogParser.parse(payload, json)
                    } catch (error: Exception) {
                        currentCoroutineContext().ensureActive()
                        throw IllegalStateException("The provider returned an unreadable model list.", error)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                val message = if (error is InterruptedIOException && error.message?.contains("timeout", true) == true) {
                    "Loading models timed out after ${timeout}s."
                } else {
                    "Could not reach the provider: ${error.message ?: "network error"}"
                }
                throw IllegalStateException(message, error)
            } finally {
                cancellationRegistration.dispose()
            }
        }

    fun chat(
        model: String,
        messages: List<Pair<String, String>>,
        temperature: Double,
        timeoutSeconds: Int,
        maxTokens: Int? = null,
    ): Flow<ChatChunk> = chatInternal(model, messages, temperature, timeoutSeconds, maxTokens = maxTokens)

    /** Runs a deliberately small request for the Settings connection check. */
    fun testConnection(model: String, timeoutSeconds: Int): Flow<ChatChunk> = chatInternal(
        model = model,
        messages = listOf("user" to "Reply with only OK."),
        temperature = 0.0,
        timeoutSeconds = timeoutSeconds,
        maxTokens = 8,
    )

    @OptIn(InternalCoroutinesApi::class)
    private fun chatInternal(
        model: String,
        messages: List<Pair<String, String>>,
        temperature: Double,
        timeoutSeconds: Int,
        maxTokens: Int?,
    ): Flow<ChatChunk> = flow {
        val config = settings.settings.first()
        val apiKey = secureStorage.getSecret(SettingsRepository.CLOUD_API_KEY)
        if (apiKey.isNullOrBlank()) {
            emit(ChatChunk.Error(OllamaError.MissingCloudKey))
            return@flow
        }
        if (model.isBlank()) {
            emit(ChatChunk.Error(OllamaError.NoModelSelected))
            return@flow
        }

        val baseUrl = config.cloudBaseUrl.trim().trimEnd('/')
        if (!baseUrl.startsWith("https://", ignoreCase = true)) {
            emit(ChatChunk.Error(OllamaError.CloudFailure("Use a secure HTTPS base URL.")))
            return@flow
        }
        val endpoint = if (baseUrl.endsWith("/v1", ignoreCase = true)) {
            "$baseUrl/chat/completions"
        } else {
            "$baseUrl/v1/chat/completions"
        }
        val requestBody = json.encodeToString(
            CloudChatRequest(
                model = model,
                messages = messages.map { CloudChatMessage(it.first, it.second) },
                temperature = temperature,
                stream = true,
                max_tokens = maxTokens?.coerceIn(1, 128),
            ),
        ).toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = runCatching {
            Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer $apiKey")
                .header("Accept", "text/event-stream")
                .post(requestBody)
                .build()
        }.getOrElse {
            emit(ChatChunk.Error(OllamaError.CloudFailure("The configured base URL is invalid.")))
            return@flow
        }

        val timeoutClient = client.newBuilder()
            .callTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
            .build()

        val call = timeoutClient.newCall(request)
        try {
            withTimeout(timeoutSeconds * 1000L) {
                val cancellationRegistration = currentCoroutineContext().job.invokeOnCompletion(
                    onCancelling = true,
                    invokeImmediately = true,
                ) { cause ->
                    if (cause is CancellationException) call.cancel()
                }
                try {
                    call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val details = response.body?.string().orEmpty()
                            .replace(apiKey, "[redacted]")
                            .take(300)
                        emit(ChatChunk.Error(OllamaError.CloudFailure("HTTP ${response.code}: $details")))
                        return@use
                    }
                    val body = response.body
                    if (body == null) {
                        emit(ChatChunk.Error(OllamaError.CloudFailure("The provider returned an empty response.")))
                        return@use
                    }
                    val contentType = response.header("Content-Type").orEmpty()
                    if (!contentType.contains("text/event-stream", ignoreCase = true)) {
                        val responseText = body.string()
                        val answer = runCatching { CloudChatStreamParser.textFromData(responseText, json) }
                            .getOrNull()
                        if (answer.isNullOrBlank()) {
                            emit(ChatChunk.Error(OllamaError.CloudFailure("The provider returned an unreadable or empty response.")))
                            return@use
                        }
                        emit(ChatChunk.Delta(answer))
                        emit(ChatChunk.Done(0))
                        return@use
                    }
                    val source = body.source()
                    var receivedText = false
                    while (!source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trimStart()
                        if (CloudChatStreamParser.isDone(data)) break
                        val delta = runCatching { CloudChatStreamParser.textFromData(data, json) }
                            .getOrElse {
                                emit(ChatChunk.Error(OllamaError.CloudFailure("The provider returned an unreadable streamed response.")))
                                return@use
                            }
                        if (!delta.isNullOrEmpty()) {
                            receivedText = true
                            emit(ChatChunk.Delta(delta))
                        }
                    }
                    if (!receivedText) {
                        emit(ChatChunk.Error(OllamaError.CloudFailure("The selected model returned no text. Try a different model.")))
                        return@use
                    }
                    emit(ChatChunk.Done(0))
                    }
                } finally {
                    cancellationRegistration.dispose()
                }
            }
        } catch (e: TimeoutCancellationException) {
            emit(ChatChunk.Error(OllamaError.Timeout(timeoutSeconds)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: InterruptedIOException) {
            currentCoroutineContext().ensureActive()
            if (e.message?.contains("timeout", ignoreCase = true) == true) {
                emit(ChatChunk.Error(OllamaError.Timeout(timeoutSeconds)))
            } else {
                emit(ChatChunk.Error(OllamaError.CloudFailure(e.message ?: "The cloud request was interrupted.")))
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            emit(ChatChunk.Error(OllamaError.CloudFailure(e.message ?: "Could not reach the configured provider.")))
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            emit(ChatChunk.Error(OllamaError.CloudFailure(e.message ?: "Unexpected provider error.")))
        }
    }.flowOn(Dispatchers.IO)
}

@Serializable
private data class CloudChatRequest(
    val model: String,
    val messages: List<CloudChatMessage>,
    val temperature: Double,
    val stream: Boolean = false,
    val max_tokens: Int? = null,
)

@Serializable
private data class CloudChatMessage(val role: String, val content: String)

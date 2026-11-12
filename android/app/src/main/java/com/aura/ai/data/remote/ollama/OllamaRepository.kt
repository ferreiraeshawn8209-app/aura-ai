package com.aura.ai.data.remote.ollama

import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import android.os.Build
import retrofit2.HttpException
import java.io.IOException
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

private class OllamaModelNotFoundException(val modelName: String) : Exception()

/**
 * The single gateway to Ollama. Every entry point returns typed results so
 * callers never have to interpret raw exceptions.
 */
@Singleton
class OllamaRepository @Inject constructor(
    private val api: OllamaApi,
    private val settings: SettingsRepository,
    private val json: Json,
) {
    private suspend fun baseUrl(): String = settings.settings.first().ollamaBaseUrl

    private fun validateEndpoint(rawValue: String): OllamaEndpointValidation {
        val candidate = if (rawValue.contains("://")) rawValue else "http://$rawValue"
        val loopback = runCatching {
            URI(candidate).host?.trim('[', ']')?.lowercase() in setOf("localhost", "127.0.0.1", "::1")
        }.getOrDefault(false)
        return OllamaEndpointPolicy.validate(
            rawValue = rawValue,
            isAndroidEmulator = isAndroidEmulator(),
            // The settings UI uses a saved loopback URL only for the explicit
            // ADB tunnel mode. The tunnel itself is user-started on the PC.
            allowLoopbackForAdbTunnel = loopback,
        )
    }

    private fun isAndroidEmulator(): Boolean =
        Build.FINGERPRINT.orEmpty().startsWith("generic", ignoreCase = true) ||
            Build.MODEL.orEmpty().contains("Emulator", ignoreCase = true) ||
            Build.HARDWARE.orEmpty().equals("goldfish", ignoreCase = true) ||
            Build.HARDWARE.orEmpty().equals("ranchu", ignoreCase = true)

    private fun isLoopbackUrl(rawValue: String): Boolean {
        val candidate = if (rawValue.contains("://")) rawValue else "http://$rawValue"
        return runCatching {
            URI(candidate).host?.trim('[', ']')?.lowercase() in setOf("localhost", "127.0.0.1", "::1")
        }.getOrDefault(false)
    }

    /** Verify the host answers and report its version. */
    suspend fun testConnection(baseUrl: String? = null): OllamaResult<String> {
        val rawHost = baseUrl ?: baseUrl()
        val host = when (val validation = validateEndpoint(rawHost)) {
            is OllamaEndpointValidation.Valid -> validation.baseUrl
            is OllamaEndpointValidation.Invalid -> return OllamaResult.Failure(OllamaError.InvalidEndpoint(validation.message))
        }
        return try {
            val version = withTimeoutOrNull(CONNECTION_PROBE_TIMEOUT_MS) {
                api.version("$host/api/version")
            } ?: return OllamaResult.Failure(OllamaError.ConnectionTimeout(CONNECTION_PROBE_TIMEOUT_SECONDS))
            OllamaResult.Success(version.version)
        } catch (e: IOException) {
            OllamaResult.Failure(OllamaError.Unreachable(host, e.message ?: "no route"))
        } catch (e: HttpException) {
            OllamaResult.Failure(OllamaError.Http(e.code(), e.message()))
        }
    }

    /** List models actually installed on the server. */
    suspend fun listModels(baseUrl: String? = null): OllamaResult<List<OllamaModel>> {
        val rawHost = baseUrl ?: baseUrl()
        val host = when (val validation = validateEndpoint(rawHost)) {
            is OllamaEndpointValidation.Valid -> validation.baseUrl
            is OllamaEndpointValidation.Invalid -> return OllamaResult.Failure(OllamaError.InvalidEndpoint(validation.message))
        }
        return try {
            val response = withTimeoutOrNull(CONNECTION_PROBE_TIMEOUT_MS) {
                api.tags("$host/api/tags")
            } ?: return OllamaResult.Failure(OllamaError.ConnectionTimeout(CONNECTION_PROBE_TIMEOUT_SECONDS))
            OllamaResult.Success(response.models.sortedBy { it.name })
        } catch (e: IOException) {
            OllamaResult.Failure(OllamaError.Unreachable(host, e.message ?: "no route"))
        } catch (e: HttpException) {
            OllamaResult.Failure(OllamaError.Http(e.code(), e.message()))
        }
    }

    /** Pull a model onto the configured PC and emit Ollama's streamed progress. */
    @OptIn(InternalCoroutinesApi::class)
    fun pullModel(model: String, baseUrl: String? = null): Flow<OllamaPullProgress> = flow {
        val normalizedModel = OllamaModelPullNamePolicy.normalize(model)
            ?: throw IllegalArgumentException("Enter a valid Ollama model name, such as qwen3:1.7b.")
        val rawHost = baseUrl ?: baseUrl()
        val host = when (val validation = validateEndpoint(rawHost)) {
            is OllamaEndpointValidation.Valid -> validation.baseUrl
            is OllamaEndpointValidation.Invalid -> throw IOException(validation.message)
        }
        val call = api.pullStream("$host/api/pull", OllamaPullRequest(normalizedModel))
        val cancellationRegistration = currentCoroutineContext().job.invokeOnCompletion(
            onCancelling = true,
            invokeImmediately = true,
        ) { cause ->
            if (cause is CancellationException) call.cancel()
        }
        try {
            val response = call.execute()
            if (!response.isSuccessful) {
                val body = response.errorBody()?.use { it.string() }.orEmpty()
                val serverError = runCatching {
                    json.decodeFromString(OllamaPullProgress.serializer(), body).error
                }.getOrNull()
                throw IOException(serverError ?: body.takeIf(String::isNotBlank)
                    ?: "Ollama could not start downloading $normalizedModel (HTTP ${response.code()}).")
            }
            val body = response.body() ?: throw IOException("Ollama returned an empty model download stream.")
            var completed = false
            body.use { responseBody ->
                responseBody.byteStream().bufferedReader().use readerScope@{ reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        currentCoroutineContext().ensureActive()
                        if (line.isNotBlank()) {
                            val progress = runCatching {
                                json.decodeFromString(OllamaPullProgress.serializer(), line)
                            }.getOrElse {
                                throw IOException("Ollama returned unreadable model-download progress.")
                            }
                            if (!progress.error.isNullOrBlank()) throw IOException(progress.error)
                            emit(progress)
                            if (progress.status.equals("success", ignoreCase = true)) completed = true
                        }
                        line = reader.readLine()
                    }
                }
            }
            if (!completed) throw IOException("Ollama stopped the download before reporting success.")
        } catch (error: IOException) {
            currentCoroutineContext().ensureActive()
            throw error
        } finally {
            cancellationRegistration.dispose()
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Stream a chat completion token-by-token. Emits [ChatChunk] deltas and a
     * terminal [ChatChunk.Done]. Errors are emitted as [ChatChunk.Error] and the
     * flow completes normally, so the UI layer stays simple.
     */
    fun chat(
        model: String,
        messages: List<OllamaChatMessage>,
        temperature: Double,
        timeoutSeconds: Int,
        numCtx: Int = 8192,
        numPredict: Int? = null,
        hostedCloud: Boolean? = null,
    ): Flow<ChatChunk> = chatInternal(
        model = model,
        messages = messages,
        temperature = temperature,
        timeoutSeconds = timeoutSeconds,
        numCtx = numCtx,
        numPredict = numPredict,
        hostedCloud = hostedCloud,
        unloadAfterResponse = false,
    )

    /** Run a one-off local probe and ask Ollama to release the model when it finishes. */
    fun chatOneShot(
        model: String,
        messages: List<OllamaChatMessage>,
        temperature: Double,
        timeoutSeconds: Int,
        numCtx: Int = 8192,
        numPredict: Int? = null,
        hostedCloud: Boolean? = null,
    ): Flow<ChatChunk> = chatInternal(
        model = model,
        messages = messages,
        temperature = temperature,
        timeoutSeconds = timeoutSeconds,
        numCtx = numCtx,
        numPredict = numPredict,
        hostedCloud = hostedCloud,
        unloadAfterResponse = true,
    )

    @OptIn(InternalCoroutinesApi::class)
    private fun chatInternal(
        model: String,
        messages: List<OllamaChatMessage>,
        temperature: Double,
        timeoutSeconds: Int,
        numCtx: Int,
        numPredict: Int?,
        hostedCloud: Boolean?,
        unloadAfterResponse: Boolean,
    ): Flow<ChatChunk> = flow {
        val config = settings.settings.first()
        val isCloud = hostedCloud ?:
            (config.aiProvider == com.aura.ai.data.settings.AiProvider.OLLAMA_CLOUD)
        val localRecovery = if (isCloud) null else OllamaPhysicalDeviceAddressRecoveryPolicy.recover(
            rawCurrentUrl = config.ollamaBaseUrl,
            lastLanBaseUrl = config.ollamaLastLanBaseUrl,
            isAndroidEmulator = isAndroidEmulator(),
            adbTunnelEnabled = isLoopbackUrl(config.ollamaBaseUrl),
        )
        if (localRecovery != null) {
            settings.setBaseUrl(localRecovery.baseUrl)
            if (localRecovery.rememberedLanUrl.isNotBlank()) {
                settings.rememberOllamaLanBaseUrl(localRecovery.rememberedLanUrl)
            }
        }
        val localBaseUrl = localRecovery?.baseUrl ?: config.ollamaBaseUrl
        val host = if (isCloud) {
            com.aura.ai.data.settings.T1000Settings.DEFAULT_OLLAMA_CLOUD_URL
        } else {
            when (val validation = validateEndpoint(localBaseUrl)) {
                is OllamaEndpointValidation.Valid -> validation.baseUrl
                is OllamaEndpointValidation.Invalid -> {
                    emit(ChatChunk.Error(OllamaError.InvalidEndpoint(validation.message)))
                    return@flow
                }
            }
                .let { validatedHost -> resolveLocalChatHost(validatedHost, model, config.ollamaLastLanBaseUrl) }
        }
        val apiKey = if (isCloud) settings.ollamaCloudApiKey() else null
        if (isCloud && apiKey.isNullOrBlank()) {
            emit(ChatChunk.Error(OllamaError.CloudFailure("Add an Ollama API key in Settings to use Gemma 4 Cloud.")))
            return@flow
        }
        // `:cloud` is a CLI alias. Direct requests to ollama.com/api/chat need
        // a concrete cloud model tag, so preserve compatibility with saved
        // settings from the earlier alias-based configuration.
        val apiModel = if (isCloud && model.equals("gemma4:cloud", ignoreCase = true)) {
            "gemma4:31b"
        } else {
            model
        }
        val request = OllamaChatRequest(
            model = apiModel,
            messages = messages,
            stream = true,
            options = OllamaOptions(temperature = temperature, numCtx = numCtx, numPredict = numPredict),
            // Qwen3 spends its small response budget thinking by default. Aura
            // shows only message.content, so disable that separate channel for
            // fast conversational answers on local and hosted Qwen3 models.
            think = false.takeIf { apiModel.startsWith("qwen3:", ignoreCase = true) || apiModel.startsWith("qwen3.", ignoreCase = true) },
            keepAlive = OllamaKeepAlivePolicy.resolve(
                isCloud = isCloud,
                userPrefersWarmModel = config.ollamaModelKeptWarm,
                handsFreeSessionActive = config.wakeWordEnabled,
                unloadAfterResponse = unloadAfterResponse,
            ),
        )
        var responseHost = host
        var responseStarted = false
        try {
            withTimeout(timeoutSeconds * 1000L) {
                try {
                    emitChatStream(host, apiKey, request) { responseStarted = true }
                } catch (error: IOException) {
                    // A phone may still target the standard Ollama port after Aura's
                    // separate, on-demand PC server has started on 11435. Retry only
                    // after that server proves it has this exact model installed.
                    currentCoroutineContext().ensureActive()
                    val fallbackHost = if (isCloud) null else localChatFallbackHost(
                        currentHost = host,
                        model = apiModel,
                        allowReachableHostWithoutModel = true,
                    )
                    if (responseStarted || fallbackHost == null) throw error
                    responseHost = fallbackHost
                    settings.setBaseUrl(fallbackHost)
                    emitChatStream(fallbackHost, apiKey, request) { responseStarted = true }
                } catch (error: OllamaModelNotFoundException) {
                    // A reachable 11434 server can still be empty or use another
                    // model store. In that case its 404 must trigger the same
                    // verified 11435 recovery as a stopped 11434 server.
                    currentCoroutineContext().ensureActive()
                    val fallbackHost = if (isCloud) null else localChatFallbackHost(host, apiModel)
                    if (responseStarted || fallbackHost == null) throw error
                    responseHost = fallbackHost
                    settings.setBaseUrl(fallbackHost)
                    emitChatStream(fallbackHost, apiKey, request) { responseStarted = true }
                }
            }
        } catch (e: TimeoutCancellationException) {
            emit(ChatChunk.Error(OllamaError.Timeout(timeoutSeconds)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: OllamaModelNotFoundException) {
            emit(ChatChunk.Error(OllamaError.ModelNotFound(e.modelName, hostedCloud = isCloud)))
        } catch (e: HttpException) {
            val msg = e.response()?.errorBody()?.string().orEmpty()
            if (e.code() == 404 || msg.contains("not found", ignoreCase = true)) {
                emit(ChatChunk.Error(OllamaError.ModelNotFound(apiModel, hostedCloud = isCloud)))
            } else {
                emit(ChatChunk.Error(OllamaError.Http(e.code(), msg)))
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            if (e.message?.contains("timeout", ignoreCase = true) == true) {
                emit(ChatChunk.Error(OllamaError.Timeout(timeoutSeconds)))
                return@flow
            }
            emit(ChatChunk.Error(OllamaError.Unreachable(responseHost, e.message ?: "connection lost")))
        }
    }.flowOn(Dispatchers.IO)

    /**
     * A phone can retain an ADB loopback URL after the tunnel has stopped.
     * Before a chat, try the configured PC LAN address only when it proves
     * reachable and serves the exact selected model. This keeps local chat
     * from failing just because Settings has not been opened since reconnecting.
     */
    private suspend fun resolveLocalChatHost(currentHost: String, model: String, lastLanHost: String): String {
        val currentIsLoopback = runCatching {
            URI(currentHost).host?.trim('[', ']')?.lowercase() in setOf("localhost", "127.0.0.1", "::1")
        }.getOrDefault(false)
        if (!currentIsLoopback) return currentHost

        val fallbackHost = when (val validation = validateEndpoint(lastLanHost)) {
            is OllamaEndpointValidation.Valid -> validation.baseUrl
            is OllamaEndpointValidation.Invalid -> return currentHost
        }
        if (fallbackHost == currentHost) return currentHost

        val selectedModelAvailable = try {
            withTimeoutOrNull(LOCAL_FALLBACK_PROBE_TIMEOUT_MS) {
                api.version("$fallbackHost/api/version")
                api.tags("$fallbackHost/api/tags").models.any { it.name == model }
            } ?: false
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            false
        }

        if (!selectedModelAvailable) return currentHost
        settings.setBaseUrl(fallbackHost)
        return fallbackHost
    }

    @OptIn(InternalCoroutinesApi::class)
    private suspend fun FlowCollector<ChatChunk>.emitChatStream(
        host: String,
        apiKey: String?,
        request: OllamaChatRequest,
        onContent: () -> Unit,
    ) {
        val call = api.chatStream(
            url = "$host/api/chat",
            authorization = apiKey?.let { "Bearer $it" },
            body = request,
        )
        val cancellationRegistration = currentCoroutineContext().job.invokeOnCompletion(
            onCancelling = true,
            invokeImmediately = true,
        ) { cause ->
            if (cause is CancellationException) call.cancel()
        }
        try {
            val response = call.execute()
            if (!response.isSuccessful) {
                val message = response.errorBody()?.use { it.string() }.orEmpty()
                if (response.code() == 404 || message.contains("not found", ignoreCase = true)) {
                    throw OllamaModelNotFoundException(request.model)
                } else {
                    emit(ChatChunk.Error(OllamaError.Http(response.code(), message)))
                }
            } else {
                val body = response.body()
                if (body == null) {
                    emit(ChatChunk.Error(OllamaError.Malformed("Empty streaming response")))
                } else {
                    body.use { responseBody ->
                        responseBody.byteStream().bufferedReader().use readerScope@{ reader ->
                            var line = reader.readLine()
                            while (line != null) {
                                if (line.isNotBlank()) {
                                    val chunk = runCatching {
                                        json.decodeFromString(OllamaChatResponse.serializer(), line)
                                    }.getOrNull()
                                    if (chunk == null) {
                                        emit(ChatChunk.Error(OllamaError.Malformed(line.take(200))))
                                        return@readerScope
                                    }
                                    chunk.message?.content?.let {
                                        if (it.isNotEmpty()) {
                                            onContent()
                                            emit(ChatChunk.Delta(it))
                                        }
                                    }
                                    if (chunk.done) {
                                        emit(ChatChunk.Done(chunk.evalCount ?: 0))
                                        return@readerScope
                                    }
                                }
                                line = reader.readLine()
                            }
                        }
                    }
                }
            }
        } catch (error: IOException) {
            // Socket cancellation turns a blocking read into IOException.
            // Check the timeout child context before mapping it as a network error.
            currentCoroutineContext().ensureActive()
            throw error
        } finally {
            cancellationRegistration.dispose()
        }
    }

    private enum class LocalModelAvailability { AVAILABLE, MISSING, UNREACHABLE }

    private suspend fun probeLocalModel(host: String, model: String): LocalModelAvailability = try {
        withTimeoutOrNull(LOCAL_FALLBACK_PROBE_TIMEOUT_MS) {
            api.version("$host/api/version")
            if (api.tags("$host/api/tags").models.any { it.name == model }) {
                LocalModelAvailability.AVAILABLE
            } else {
                LocalModelAvailability.MISSING
            }
        } ?: LocalModelAvailability.UNREACHABLE
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        currentCoroutineContext().ensureActive()
        LocalModelAvailability.UNREACHABLE
    }

    /** Recover local chat through a reachable alternate port, even when that server lacks the model. */
    private suspend fun localChatFallbackHost(
        currentHost: String,
        model: String,
        allowReachableHostWithoutModel: Boolean = false,
    ): String? {
        val alternateHost = OllamaLocalPortFallbackPolicy.fallbackUrl(currentHost)
        if (alternateHost != null) {
            when (probeLocalModel(alternateHost, model)) {
                LocalModelAvailability.AVAILABLE -> return alternateHost
                LocalModelAvailability.MISSING -> if (allowReachableHostWithoutModel) return alternateHost
                LocalModelAvailability.UNREACHABLE -> Unit
            }
        }

        val tunnelHost = adbTunnelFallbackUrl(currentHost)
        if (tunnelHost != null) {
            when (probeLocalModel(tunnelHost, model)) {
                LocalModelAvailability.AVAILABLE -> {
                    settings.rememberOllamaLanBaseUrl(currentHost)
                    return tunnelHost
                }
                LocalModelAvailability.MISSING -> if (allowReachableHostWithoutModel) {
                    settings.rememberOllamaLanBaseUrl(currentHost)
                    return tunnelHost
                }
                LocalModelAvailability.UNREACHABLE -> Unit
            }
        }
        return null
    }

    /** Retry through the connected phone's ADB reverse bridge after its saved PC Wi-Fi route fails. */
    private fun adbTunnelFallbackUrl(currentUrl: String): String? {
        val uri = runCatching { URI(currentUrl.trim()) }.getOrNull() ?: return null
        val host = uri.host?.trim('[', ']') ?: return null
        if (uri.scheme?.equals("http", ignoreCase = true) != true ||
            uri.port !in setOf(STANDARD_OLLAMA_PORT, AURA_OLLAMA_PORT) ||
            uri.rawUserInfo != null || !uri.rawQuery.isNullOrEmpty() || !uri.rawFragment.isNullOrEmpty() ||
            (!uri.rawPath.isNullOrEmpty() && uri.rawPath != "/") || !host.isPrivateIpv4()
        ) return null
        return ADB_TUNNEL_OLLAMA_URL
    }

    private fun String.isPrivateIpv4(): Boolean {
        val octets = split('.')
        if (octets.size != 4 || octets.any { it.isEmpty() || it.length > 3 || it.any { char -> !char.isDigit() } }) return false
        val values = octets.map { it.toIntOrNull()?.takeIf { part -> part in 0..255 } ?: return false }
        return values[0] == 10 ||
            (values[0] == 192 && values[1] == 168) ||
            (values[0] == 172 && values[1] in 16..31)
    }

    private companion object {
        const val CONNECTION_PROBE_TIMEOUT_MS = 8_000L
        const val CONNECTION_PROBE_TIMEOUT_SECONDS = 8
        const val LOCAL_FALLBACK_PROBE_TIMEOUT_MS = 3_000L
        const val STANDARD_OLLAMA_PORT = 11434
        const val AURA_OLLAMA_PORT = 11435
        const val ADB_TUNNEL_OLLAMA_URL = "http://127.0.0.1:11436"
    }
}

sealed interface ChatChunk {
    data class Delta(val text: String) : ChatChunk
    data class Done(val evalCount: Int) : ChatChunk
    data class Error(val error: OllamaError) : ChatChunk
}

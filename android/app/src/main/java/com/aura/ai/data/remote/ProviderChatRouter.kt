package com.aura.ai.data.remote

import com.aura.ai.agent.ProviderFallbackPolicy
import com.aura.ai.agent.ProviderRoute
import com.aura.ai.data.remote.ollama.ChatChunk
import com.aura.ai.data.remote.ollama.OllamaError
import com.aura.ai.data.remote.ollama.OllamaChatMessage
import com.aura.ai.data.remote.ollama.OllamaRepository
import com.aura.ai.data.settings.AiProvider
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import javax.inject.Inject
import javax.inject.Singleton

data class ProviderChatResult(
    val text: String,
    val provider: AiProvider,
)

/** Routes a request through configured providers, buffering each attempt so a
 * failed model's partial output is discarded before the next provider is tried. */
@Singleton
class ProviderChatRouter @Inject constructor(
    private val ollama: OllamaRepository,
    private val cloud: CloudChatRepository,
    private val settings: SettingsRepository,
) {
    private val failureCooldown = ProviderFailureCooldown()

    suspend fun complete(
        config: T1000Settings,
        messages: List<Pair<String, String>>,
        temperature: Double,
        timeoutSeconds: Int,
        voiceMode: Boolean = false,
        numCtx: Int = 8192,
        maxOutputTokens: Int? = null,
        maxOutputCharacters: Int? = null,
        onToken: suspend (String) -> Unit = {},
        onDiscardPartial: suspend () -> Unit = {},
        onFallback: suspend (ProviderRoute, ProviderRoute, String) -> Unit = { _, _, _ -> },
    ): ProviderChatResult {
        val configuredModels = mapOf(
            AiProvider.OLLAMA to config.selectedModel,
            AiProvider.OLLAMA_CLOUD to config.ollamaCloudModel.takeIf { settings.hasOllamaCloudApiKey() },
            AiProvider.OPENAI_COMPATIBLE to config.cloudModel.takeIf { settings.hasCloudApiKey() },
        )
        val routes = if (config.automaticProviderFallback) {
            ProviderFallbackPolicy.ordered(config.aiProvider, configuredModels)
        } else {
            ProviderFallbackPolicy.ordered(config.aiProvider, mapOf(config.aiProvider to configuredModels[config.aiProvider]))
        }
        check(routes.isNotEmpty()) {
            "No usable model provider is configured. Select a PC model after Ollama is running, or save a cloud model and API key in Aura Settings."
        }

        val routeSelection = failureCooldown.selectRoutes(routes, config.automaticProviderFallback)
        val routesToTry = routeSelection.routes
        val preferredRoute = routes.first()
        if (preferredRoute in routeSelection.skippedRoutes) {
            val replacementRoute = routesToTry.first()
            onFallback(preferredRoute, replacementRoute, ProviderFailureCooldown.COOLDOWN_MESSAGE)
        }

        var lastError = "No configured model provider could answer the request."
        for ((index, route) in routesToTry.withIndex()) {
            val output = StringBuilder()
            var partialPublished = false
            try {
                val chunks = request(
                    route = route,
                    messages = messages,
                    temperature = temperature,
                    timeoutSeconds = timeoutForAttempt(
                        route = route,
                        configuredTimeoutSeconds = timeoutSeconds,
                        hasNextProvider = routesToTry.getOrNull(index + 1) != null,
                        voiceMode = voiceMode,
                    ),
                    numCtx = numCtx,
                    maxOutputTokens = maxOutputTokens,
                )
                var streamError: OllamaError? = null
                chunks.collect { chunk ->
                    when (chunk) {
                        is ChatChunk.Delta -> {
                            if (maxOutputCharacters != null && output.length + chunk.text.length > maxOutputCharacters) {
                                throw ProviderAttemptException("The model response exceeded the ${maxOutputCharacters}-character limit.")
                            }
                            output.append(chunk.text)
                            if (chunk.text.isNotEmpty()) {
                                onToken(chunk.text)
                                partialPublished = true
                            }
                        }
                        is ChatChunk.Done -> Unit
                        is ChatChunk.Error -> streamError = chunk.error
                    }
                }
                streamError?.let { throw ProviderAttemptException(it.message, it) }
                check(output.isNotBlank()) { "${route.displayName} returned an empty answer." }
                failureCooldown.recordSuccess(route)
                return ProviderChatResult(output.toString(), route.provider)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                lastError = failure.message ?: "${route.displayName} did not respond."
                (failure as? ProviderAttemptException)?.ollamaError
                    ?.let { failureCooldown.recordFailure(route, it) }
                if (partialPublished) onDiscardPartial()
                val nextRoute = routesToTry.getOrNull(index + 1)
                if (nextRoute != null) onFallback(route, nextRoute, lastError)
            }
        }
        throw IllegalStateException(lastError)
    }

    private fun request(
        route: ProviderRoute,
        messages: List<Pair<String, String>>,
        temperature: Double,
        timeoutSeconds: Int,
        numCtx: Int,
        maxOutputTokens: Int?,
    ) = when (route.provider) {
        AiProvider.OLLAMA -> ollama.chat(
            model = route.model,
            messages = messages.map { OllamaChatMessage(it.first, it.second) },
            temperature = temperature,
            timeoutSeconds = timeoutSeconds,
            numCtx = numCtx,
            numPredict = maxOutputTokens,
            hostedCloud = false,
        )
        AiProvider.OLLAMA_CLOUD -> ollama.chat(
            model = route.model,
            messages = messages.map { OllamaChatMessage(it.first, it.second) },
            temperature = temperature,
            timeoutSeconds = timeoutSeconds,
            numCtx = numCtx,
            numPredict = maxOutputTokens,
            hostedCloud = true,
        )
        AiProvider.OPENAI_COMPATIBLE -> cloud.chat(
            model = route.model,
            messages = messages,
            temperature = temperature,
            timeoutSeconds = timeoutSeconds,
            maxTokens = maxOutputTokens,
        )
    }

    private fun timeoutForAttempt(
        route: ProviderRoute,
        configuredTimeoutSeconds: Int,
        hasNextProvider: Boolean,
        voiceMode: Boolean,
    ): Int {
        if (voiceMode) {
            // Hands-free replies should not inherit the full text-chat timeout.
            // Give a local-only route longer to finish a cold start, but still
            // cap it so a voice turn cannot sit silently for two minutes.
            val voiceAttemptLimit = when {
                route.provider == AiProvider.OLLAMA && hasNextProvider -> MAX_VOICE_LOCAL_FALLBACK_ATTEMPT_TIMEOUT_SECONDS
                route.provider == AiProvider.OLLAMA -> MAX_VOICE_LOCAL_ONLY_ATTEMPT_TIMEOUT_SECONDS
                else -> MAX_VOICE_HOSTED_ATTEMPT_TIMEOUT_SECONDS
            }
            return minOf(configuredTimeoutSeconds, voiceAttemptLimit)
        }
        if (!hasNextProvider) return configuredTimeoutSeconds
        val maxAttemptSeconds = if (route.provider == AiProvider.OLLAMA) {
            MAX_LOCAL_FALLBACK_ATTEMPT_TIMEOUT_SECONDS
        } else {
            MAX_HOSTED_FALLBACK_ATTEMPT_TIMEOUT_SECONDS
        }
        return minOf(configuredTimeoutSeconds, maxAttemptSeconds)
    }

    private companion object {
        // Keep text fallback aligned with Aura's 45-second startup threshold.
        const val MAX_LOCAL_FALLBACK_ATTEMPT_TIMEOUT_SECONDS = 45
        // Voice mode prioritizes a complete, timely answer over a slow cold load.
        // If a backup exists, the local route gets 30 seconds before falling back.
        const val MAX_VOICE_LOCAL_FALLBACK_ATTEMPT_TIMEOUT_SECONDS = 30
        // A local-only voice request gets a little longer for Ollama cold start,
        // but never inherits the text-chat timeout (commonly 120 seconds).
        const val MAX_VOICE_LOCAL_ONLY_ATTEMPT_TIMEOUT_SECONDS = 60
        const val MAX_VOICE_HOSTED_ATTEMPT_TIMEOUT_SECONDS = 30
        const val MAX_HOSTED_FALLBACK_ATTEMPT_TIMEOUT_SECONDS = 30
    }

    private class ProviderAttemptException(
        message: String,
        val ollamaError: OllamaError? = null,
    ) : Exception(message)
}

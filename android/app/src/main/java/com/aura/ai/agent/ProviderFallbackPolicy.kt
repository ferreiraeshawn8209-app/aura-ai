package com.aura.ai.agent

import com.aura.ai.data.settings.AiProvider

/**
 * Keeps the user's selected provider first, then prefers the private local model
 * before moving to configured hosted providers.
 */
internal object ProviderFallbackPolicy {
    fun ordered(
        preferred: AiProvider,
        configuredModels: Map<AiProvider, String?>,
    ): List<ProviderRoute> {
        val preferenceOrder = listOf(
            preferred,
            AiProvider.OLLAMA,
            AiProvider.OLLAMA_CLOUD,
            AiProvider.OPENAI_COMPATIBLE,
        ).distinct()

        return preferenceOrder.mapNotNull { provider ->
            configuredModels[provider]
                ?.trim()
                ?.takeIf(String::isNotBlank)
                ?.let { ProviderRoute(provider, it) }
        }
    }
}

data class ProviderRoute(
    val provider: AiProvider,
    val model: String,
) {
    val displayName: String
        get() = when (provider) {
            AiProvider.OLLAMA -> "local Ollama"
            AiProvider.OLLAMA_CLOUD -> "Ollama Cloud"
            AiProvider.OPENAI_COMPATIBLE -> "your configured cloud provider"
        }

    val isHosted: Boolean
        get() = provider != AiProvider.OLLAMA
}

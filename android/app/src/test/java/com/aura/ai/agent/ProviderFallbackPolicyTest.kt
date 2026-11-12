package com.aura.ai.agent

import com.aura.ai.data.settings.AiProvider
import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderFallbackPolicyTest {
    @Test
    fun keepsPreferredProviderFirstAndUsesLocalBeforeOtherCloudProviders() {
        val routes = ProviderFallbackPolicy.ordered(
            preferred = AiProvider.OPENAI_COMPATIBLE,
            configuredModels = mapOf(
                AiProvider.OLLAMA to "qwen3:4b",
                AiProvider.OLLAMA_CLOUD to "gemma4:31b",
                AiProvider.OPENAI_COMPATIBLE to "openrouter/model",
            ),
        )

        assertEquals(
            listOf(AiProvider.OPENAI_COMPATIBLE, AiProvider.OLLAMA, AiProvider.OLLAMA_CLOUD),
            routes.map(ProviderRoute::provider),
        )
    }

    @Test
    fun omitsUnconfiguredModelsAndAvoidsDuplicatePreferredProvider() {
        val routes = ProviderFallbackPolicy.ordered(
            preferred = AiProvider.OLLAMA,
            configuredModels = mapOf(
                AiProvider.OLLAMA to "qwen3:4b",
                AiProvider.OLLAMA_CLOUD to " ",
                AiProvider.OPENAI_COMPATIBLE to null,
            ),
        )

        assertEquals(listOf(AiProvider.OLLAMA), routes.map(ProviderRoute::provider))
    }
}

package com.aura.ai.builder

import com.aura.ai.agent.ProviderFallbackPolicy
import com.aura.ai.data.settings.AiProvider
import com.aura.ai.data.settings.T1000Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppBuilderProviderPolicyTest {
    @Test
    fun localBuildNeverFallsBackToPaidHostedProviders() {
        val saved = T1000Settings(
            aiProvider = AiProvider.OLLAMA,
            selectedModel = "qwen3:4b-q4_K_M",
            automaticProviderFallback = true,
        )

        val effective = AppBuilderProviderPolicy.forBuild(saved)
        val configuredModels = mapOf(
                AiProvider.OLLAMA to effective.selectedModel,
                AiProvider.OLLAMA_CLOUD to effective.ollamaCloudModel,
                AiProvider.OPENAI_COMPATIBLE to effective.cloudModel,
            )
        val routes = ProviderFallbackPolicy.ordered(
            effective.aiProvider,
            if (effective.automaticProviderFallback) configuredModels else mapOf(effective.aiProvider to configuredModels[effective.aiProvider]),
        )

        assertEquals(AiProvider.OLLAMA, effective.aiProvider)
        assertEquals("qwen3:4b-q4_K_M", effective.selectedModel)
        assertFalse(effective.automaticProviderFallback)
        assertEquals(listOf(AiProvider.OLLAMA), routes.map { it.provider })
    }

    @Test
    fun explicitlySelectedCloudProviderIsNotRewrittenAsLocal() {
        val saved = T1000Settings(
            aiProvider = AiProvider.OLLAMA_CLOUD,
            automaticProviderFallback = false,
        )

        val effective = AppBuilderProviderPolicy.forBuild(saved)

        assertEquals(AiProvider.OLLAMA_CLOUD, effective.aiProvider)
        assertFalse(effective.automaticProviderFallback)
        assertTrue(effective.ollamaCloudModel.isNotBlank())
    }

    @Test
    fun generationHasAPrototypeSizedOutputBudget() {
        assertEquals(3_072, AppBuilderGenerationPolicy.MAX_OUTPUT_TOKENS)
        assertEquals(60_000, AppBuilderGenerationPolicy.MAX_OUTPUT_CHARACTERS)
    }
}

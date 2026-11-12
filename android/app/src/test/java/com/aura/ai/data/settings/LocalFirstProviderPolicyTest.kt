package com.aura.ai.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalFirstProviderPolicyTest {
    @Test
    fun freshPreferencesPreferLocalOllama() {
        assertEquals(
            AiProvider.OLLAMA,
            LocalFirstProviderPolicy.resolve(
                savedProvider = null,
                savedLocalModel = null,
                savedCloudModel = null,
                cloudKeyConfigured = false,
            ),
        )
    }

    @Test
    fun unconfiguredLegacyOpenRouterChoiceMovesToLocalOllama() {
        assertEquals(
            AiProvider.OLLAMA,
            LocalFirstProviderPolicy.resolve(
                savedProvider = AiProvider.OPENAI_COMPATIBLE,
                savedLocalModel = null,
                savedCloudModel = "",
                cloudKeyConfigured = false,
            ),
        )
    }

    @Test
    fun workingSavedCloudChoiceIsPreserved() {
        assertEquals(
            AiProvider.OPENAI_COMPATIBLE,
            LocalFirstProviderPolicy.resolve(
                savedProvider = AiProvider.OPENAI_COMPATIBLE,
                savedLocalModel = null,
                savedCloudModel = "openrouter/auto",
                cloudKeyConfigured = true,
            ),
        )
    }

    @Test
    fun explicitCloudChoiceWithSavedLocalModelIsPreserved() {
        assertEquals(
            AiProvider.OPENAI_COMPATIBLE,
            LocalFirstProviderPolicy.resolve(
                savedProvider = AiProvider.OPENAI_COMPATIBLE,
                savedLocalModel = "qwen3:4b-q4_K_M",
                savedCloudModel = "",
                cloudKeyConfigured = false,
            ),
        )
    }
}

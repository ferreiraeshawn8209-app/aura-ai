package com.aura.ai.data.remote.ollama

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OllamaModelPullNamePolicyTest {
    @Test
    fun acceptsSimpleNamesAndExplicitTags() {
        assertEquals("qwen3:1.7b", OllamaModelPullNamePolicy.normalize(" qwen3:1.7b "))
        assertEquals("qwen3:4b-q4_K_M", OllamaModelPullNamePolicy.normalize("qwen3:4b-q4_K_M"))
        assertEquals("library/model:latest", OllamaModelPullNamePolicy.normalize("library/model:latest"))
    }

    @Test
    fun rejectsBlankMalformedAndOverlongNames() {
        assertNull(OllamaModelPullNamePolicy.normalize("  "))
        assertNull(OllamaModelPullNamePolicy.normalize("http://example.com/model"))
        assertNull(OllamaModelPullNamePolicy.normalize("../model"))
        assertNull(OllamaModelPullNamePolicy.normalize("model name"))
        assertNull(OllamaModelPullNamePolicy.normalize("m".repeat(161)))
    }
}

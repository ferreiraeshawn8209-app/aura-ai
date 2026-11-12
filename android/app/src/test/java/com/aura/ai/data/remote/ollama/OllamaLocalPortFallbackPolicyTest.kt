package com.aura.ai.data.remote.ollama

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OllamaLocalPortFallbackPolicyTest {
    @Test
    fun switchesBetweenStandardAndAuraPortsForPrivateLanHosts() {
        assertEquals(
            "http://192.168.8.16:11435",
            OllamaLocalPortFallbackPolicy.fallbackUrl("http://192.168.8.16:11434"),
        )
        assertEquals(
            "http://10.0.0.5:11435",
            OllamaLocalPortFallbackPolicy.fallbackUrl("http://10.0.0.5:11434/"),
        )
        assertEquals(
            "http://192.168.8.16:11434",
            OllamaLocalPortFallbackPolicy.fallbackUrl("http://192.168.8.16:11435"),
        )
    }

    @Test
    fun doesNotRewriteOtherHostsPortsOrPaths() {
        listOf(
            "http://localhost:11434",
            "http://127.0.0.1:11434",
            "http://8.8.8.8:11434",
            "https://192.168.8.16:11434",
            "http://192.168.8.16:11436",
            "http://192.168.8.16:11434/api",
        ).forEach { url -> assertNull(url, OllamaLocalPortFallbackPolicy.fallbackUrl(url)) }
    }

    @Test
    fun persistsAnEmptyAlternateServerOnlyWhenTheRequestedRouteFailed() {
        assertTrue(OllamaLocalPortFallbackPolicy.shouldPersistFallback(currentRouteFailed = true, fallbackModelCount = 0))
        assertFalse(OllamaLocalPortFallbackPolicy.shouldPersistFallback(currentRouteFailed = false, fallbackModelCount = 0))
        assertTrue(OllamaLocalPortFallbackPolicy.shouldPersistFallback(currentRouteFailed = false, fallbackModelCount = 1))
    }
}

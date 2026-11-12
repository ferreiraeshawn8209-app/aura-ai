package com.aura.ai.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OllamaAdbTunnelFallbackPolicyTest {
    @Test
    fun privatePcAddressCanFallBackToTheAdbTunnel() {
        assertEquals(
            OllamaAdbTunnelFallbackPolicy.TUNNEL_URL,
            OllamaAdbTunnelFallbackPolicy.fallbackUrl(
                currentUrl = "http://192.168.8.16:11435",
                adbTunnelEnabled = false,
            ),
        )
    }

    @Test
    fun doesNotRepeatAnEnabledTunnelOrRedirectNonPrivateHosts() {
        assertEquals(
            null,
            OllamaAdbTunnelFallbackPolicy.fallbackUrl(
                currentUrl = "http://192.168.8.16:11435",
                adbTunnelEnabled = true,
            ),
        )
        assertEquals(
            null,
            OllamaAdbTunnelFallbackPolicy.fallbackUrl(
                currentUrl = "https://ollama.example.com",
                adbTunnelEnabled = false,
            ),
        )
    }

    @Test
    fun keepsAReachableTunnelAfterAnActualRouteFailureEvenWithNoModels() {
        assertTrue(OllamaAdbTunnelFallbackPolicy.shouldPersistFallback(currentRouteFailed = true, fallbackModelCount = 0))
        assertFalse(OllamaAdbTunnelFallbackPolicy.shouldPersistFallback(currentRouteFailed = false, fallbackModelCount = 0))
        assertTrue(OllamaAdbTunnelFallbackPolicy.shouldPersistFallback(currentRouteFailed = false, fallbackModelCount = 1))
    }
}

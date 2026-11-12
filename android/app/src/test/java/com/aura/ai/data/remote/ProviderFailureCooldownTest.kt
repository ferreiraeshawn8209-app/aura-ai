package com.aura.ai.data.remote

import com.aura.ai.agent.ProviderRoute
import com.aura.ai.data.remote.ollama.OllamaError
import com.aura.ai.data.settings.AiProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderFailureCooldownTest {
    private val local = ProviderRoute(AiProvider.OLLAMA, "qwen3:1.7b")
    private val cloud = ProviderRoute(AiProvider.OPENAI_COMPATIBLE, "openrouter/example")

    @Test
    fun skipsRecentlyUnreachableLocalRouteWhenBackupIsConfigured() {
        val cooldown = ProviderFailureCooldown(nowMs = { 100L }, cooldownMs = 30_000L)
        cooldown.recordFailure(local, OllamaError.Unreachable("192.168.8.16:11434", "refused"))

        val selection = cooldown.selectRoutes(listOf(local, cloud), automaticFallback = true)

        assertEquals(listOf(cloud), selection.routes)
        assertEquals(listOf(local), selection.skippedRoutes)
    }

    @Test
    fun restoresLocalRouteAfterCooldownExpires() {
        var now = 100L
        val cooldown = ProviderFailureCooldown(nowMs = { now }, cooldownMs = 30_000L)
        cooldown.recordFailure(local, OllamaError.Timeout(15))

        now += 29_999L
        assertEquals(listOf(cloud), cooldown.selectRoutes(listOf(local, cloud), true).routes)

        now += 1L
        val selection = cooldown.selectRoutes(listOf(local, cloud), true)
        assertEquals(listOf(local, cloud), selection.routes)
        assertTrue(selection.skippedRoutes.isEmpty())
    }

    @Test
    fun neverSkipsTheOnlyRouteOrWhenAutomaticFallbackIsDisabled() {
        val cooldown = ProviderFailureCooldown(nowMs = { 100L })
        cooldown.recordFailure(local, OllamaError.ConnectionTimeout(5))

        assertEquals(listOf(local), cooldown.selectRoutes(listOf(local), true).routes)
        assertEquals(listOf(local, cloud), cooldown.selectRoutes(listOf(local, cloud), false).routes)
    }

    @Test
    fun onlyConnectionFailuresAreCooledDownAndSuccessClearsTheFailure() {
        val cooldown = ProviderFailureCooldown(nowMs = { 100L })
        cooldown.recordFailure(local, OllamaError.Http(401, "unauthorized"))
        assertFalse(local in cooldown.selectRoutes(listOf(local, cloud), true).skippedRoutes)

        cooldown.recordFailure(local, OllamaError.Unreachable("192.168.8.16:11434", "refused"))
        assertTrue(local in cooldown.selectRoutes(listOf(local, cloud), true).skippedRoutes)

        cooldown.recordSuccess(local)
        assertFalse(local in cooldown.selectRoutes(listOf(local, cloud), true).skippedRoutes)
    }
}

package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class WakeWordRetryPolicyTest {
    @Test
    fun increasesDelayUntilConfiguredMaximum() {
        val policy = WakeWordRetryPolicy(initialDelayMs = 2_000L, maxDelayMs = 10_000L)

        assertEquals(2_000L, policy.nextDelayMs())
        assertEquals(4_000L, policy.nextDelayMs())
        assertEquals(8_000L, policy.nextDelayMs())
        assertEquals(10_000L, policy.nextDelayMs())
        assertEquals(10_000L, policy.nextDelayMs())
    }

    @Test
    fun resetRestartsAtInitialDelay() {
        val policy = WakeWordRetryPolicy(initialDelayMs = 2_000L, maxDelayMs = 10_000L)
        repeat(4) { policy.nextDelayMs() }

        policy.reset()

        assertEquals(2_000L, policy.nextDelayMs())
    }
}

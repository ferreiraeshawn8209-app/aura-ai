package com.aura.ai.voice

/** Bounded exponential backoff for recoverable microphone/model failures. */
internal class WakeWordRetryPolicy(
    private val initialDelayMs: Long = 2_000L,
    private val maxDelayMs: Long = 30_000L,
) {
    private var delayMs = initialDelayMs

    fun nextDelayMs(): Long {
        val retryDelay = delayMs
        delayMs = (delayMs * 2).coerceAtMost(maxDelayMs)
        return retryDelay
    }

    fun reset() {
        delayMs = initialDelayMs
    }
}

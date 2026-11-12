package com.aura.ai.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/** Tracks release of Aura's persistent wake listener before one-shot dictation starts. */
internal class WakeWordMicrophoneCaptureLease {
    private val activeCaptureCount = MutableStateFlow(0)

    val isCaptureActive: Boolean
        get() = activeCaptureCount.value > 0

    fun captureStarted() {
        activeCaptureCount.update { it + 1 }
    }

    fun captureReleased() {
        activeCaptureCount.update { (it - 1).coerceAtLeast(0) }
    }

    suspend fun awaitRelease(timeoutMs: Long): Boolean {
        if (activeCaptureCount.value == 0) return true
        return withTimeoutOrNull(timeoutMs) {
            activeCaptureCount.first { it == 0 }
            true
        } ?: false
    }
}

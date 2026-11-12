package com.aura.ai.voice

import java.util.concurrent.atomic.AtomicLong

/** Rejects late callbacks from a recognizer after Aura starts a newer attempt. */
internal class SpeechRecognitionAttemptGate {
    private val generation = AtomicLong(0L)

    fun begin(): Long = generation.incrementAndGet()

    fun invalidate() {
        generation.incrementAndGet()
    }

    fun isCurrent(attempt: Long): Boolean = generation.get() == attempt
}

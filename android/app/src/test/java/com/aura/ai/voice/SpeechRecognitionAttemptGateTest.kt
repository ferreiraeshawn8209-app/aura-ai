package com.aura.ai.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechRecognitionAttemptGateTest {
    @Test
    fun startingANewerRecognizerRejectsCallbacksFromThePreviousOne() {
        val gate = SpeechRecognitionAttemptGate()
        val platformAttempt = gate.begin()

        assertTrue(gate.isCurrent(platformAttempt))

        val retryAttempt = gate.begin()

        assertFalse(gate.isCurrent(platformAttempt))
        assertTrue(gate.isCurrent(retryAttempt))
    }

    @Test
    fun switchingToOfflineRecognitionInvalidatesPlatformCallbacks() {
        val gate = SpeechRecognitionAttemptGate()
        val platformAttempt = gate.begin()

        gate.invalidate()

        assertFalse(gate.isCurrent(platformAttempt))
    }
}

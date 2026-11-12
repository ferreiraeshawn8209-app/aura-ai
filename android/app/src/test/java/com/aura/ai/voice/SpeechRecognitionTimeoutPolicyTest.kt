package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechRecognitionTimeoutPolicyTest {
    @Test
    fun doesNotRestartTheMicrophoneAfterSpeechEndedAndFinalizationTimedOut() {
        assertFalse(
            SpeechRecognitionTimeoutPolicy.mayRestartWithOfflineCapture(
                SpeechRecognitionTimeoutPolicy.Phase.WAITING_FOR_FINAL_RESULT,
            ),
        )
    }

    @Test
    fun canStillFallbackToOfflineCaptureBeforeSpeechFinishes() {
        assertTrue(
            SpeechRecognitionTimeoutPolicy.mayRestartWithOfflineCapture(
                SpeechRecognitionTimeoutPolicy.Phase.WAITING_FOR_SPEECH,
            ),
        )
        assertTrue(
            SpeechRecognitionTimeoutPolicy.mayRestartWithOfflineCapture(
                SpeechRecognitionTimeoutPolicy.Phase.SPEAKING,
            ),
        )
    }

    @Test
    fun onlyRetriesAPlatformErrorWhileTheUserCouldStillBeSpeaking() {
        assertTrue(SpeechRecognitionTimeoutPolicy.mayRestartAfterPlatformError(speechHasEnded = false))
        assertFalse(SpeechRecognitionTimeoutPolicy.mayRestartAfterPlatformError(speechHasEnded = true))
    }

    @Test
    fun everyRecognizerPhaseHasAFiniteHelpfulRecoveryTimeout() {
        val loadingOfflineModel = SpeechRecognitionTimeoutPolicy.timeoutFor(
            SpeechRecognitionTimeoutPolicy.Phase.LOADING_OFFLINE_MODEL,
        )
        val waitingForSpeech = SpeechRecognitionTimeoutPolicy.timeoutFor(
            SpeechRecognitionTimeoutPolicy.Phase.WAITING_FOR_SPEECH,
        )
        val speaking = SpeechRecognitionTimeoutPolicy.timeoutFor(
            SpeechRecognitionTimeoutPolicy.Phase.SPEAKING,
        )
        val waitingForFinal = SpeechRecognitionTimeoutPolicy.timeoutFor(
            SpeechRecognitionTimeoutPolicy.Phase.WAITING_FOR_FINAL_RESULT,
        )

        assertTrue(loadingOfflineModel.delayMs in 20_000..90_000)
        assertTrue(waitingForSpeech.delayMs in 1..20_000)
        assertTrue(speaking.delayMs in 20_000..60_000)
        assertEquals(5_000L, waitingForFinal.delayMs)
        assertTrue(loadingOfflineModel.message.isNotBlank())
        assertTrue(waitingForSpeech.message.isNotBlank())
        assertTrue(speaking.message.isNotBlank())
        assertTrue(waitingForFinal.message.isNotBlank())
        assertEquals(
            4,
            setOf(loadingOfflineModel.message, waitingForSpeech.message, speaking.message, waitingForFinal.message).size,
        )
    }

    @Test
    fun handoffCanUseAShortBoundedWaitForMoreSpeech() {
        val timeout = SpeechRecognitionTimeoutPolicy.timeoutFor(
            SpeechRecognitionTimeoutPolicy.Phase.WAITING_FOR_SPEECH,
            noSpeechTimeoutMs = 4_000L,
        )

        assertEquals(4_000L, timeout.delayMs)
        assertEquals(
            SpeechRecognitionTimeoutPolicy.timeoutFor(SpeechRecognitionTimeoutPolicy.Phase.WAITING_FOR_SPEECH).message,
            timeout.message,
        )
    }

    @Test
    fun clampsTheCustomNoSpeechWaitToAValidRange() {
        assertEquals(
            1L,
            SpeechRecognitionTimeoutPolicy.timeoutFor(
                SpeechRecognitionTimeoutPolicy.Phase.WAITING_FOR_SPEECH,
                noSpeechTimeoutMs = 0L,
            ).delayMs,
        )
        assertEquals(
            15_000L,
            SpeechRecognitionTimeoutPolicy.timeoutFor(
                SpeechRecognitionTimeoutPolicy.Phase.WAITING_FOR_SPEECH,
                noSpeechTimeoutMs = 60_000L,
            ).delayMs,
        )
    }
}

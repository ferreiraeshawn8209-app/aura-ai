package com.aura.ai.voice

import android.speech.SpeechRecognizer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpeechRecognitionErrorMessagesTest {
    @Test
    fun unsupportedLanguageExplainsWhatToChange() {
        val message = SpeechRecognitionErrorMessages.fromCode(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED)

        assertTrue(message.contains("doesn't support this language"))
        assertTrue(message.contains("Android settings"))
        assertTrue(SpeechRecognitionErrorMessages.isLanguageFailure(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED))
    }

    @Test
    fun unavailableLanguageSuggestsDownloadingItsSpeechPack() {
        val message = SpeechRecognitionErrorMessages.fromCode(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)

        assertTrue(message.contains("isn't available yet"))
        assertTrue(message.contains("Download its speech pack"))
        assertTrue(SpeechRecognitionErrorMessages.isLanguageFailure(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE))
    }

    @Test
    fun otherRecognitionErrorsAreNotTreatedAsLanguageFailures() {
        assertFalse(SpeechRecognitionErrorMessages.isLanguageFailure(SpeechRecognizer.ERROR_NETWORK))
        assertFalse(SpeechRecognitionErrorMessages.isLanguageFailure(SpeechRecognizer.ERROR_NO_MATCH))
    }

    @Test
    fun emptyCaptureFailureUsesShortRetryPrompt() {
        assertEquals(
            "I didn't catch that. Try saying it again.",
            SpeechRecognitionErrorMessages.forCaptureFailure(null),
        )
        assertEquals(
            "I didn't catch that. Try saying it again.",
            SpeechRecognitionErrorMessages.forCaptureFailure("  "),
        )
    }

    @Test
    fun captureFailureExplainsMicrophonePermissionAndNoSpeech() {
        assertTrue(
            SpeechRecognitionErrorMessages.forCaptureFailure("Microphone permission is required.")
                .contains("Allow it in Android settings"),
        )
        assertTrue(
            SpeechRecognitionErrorMessages.forCaptureFailure("No speech detected — try again.")
                .contains("listening prompt"),
        )
    }

    @Test
    fun captureFailurePreservesTrimmedDiagnosticDetailsWithinALimit() {
        val message = SpeechRecognitionErrorMessages.forCaptureFailure("Offline model\nfailed: ${"x".repeat(300)}")

        assertTrue(message.startsWith("Speech recognition failed. Try again. Details: Offline model failed:"))
        assertEquals(160, message.substringAfter("Details: ").length)
    }
}

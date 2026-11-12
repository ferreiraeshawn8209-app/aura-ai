package com.aura.ai.voice

import android.speech.SpeechRecognizer

internal object SpeechRecognitionErrorMessages {
    fun forCaptureFailure(message: String?): String {
        val detail = message.orEmpty().replace(Regex("\\s+"), " ").trim()
        if (detail.isBlank()) return "I didn't catch that. Try saying it again."

        return when {
            detail.contains("microphone permission", ignoreCase = true) ->
                "Aura needs microphone permission to listen. Allow it in Android settings, then try again."
            detail.contains("no speech", ignoreCase = true) ||
                detail.contains("no match", ignoreCase = true) ||
                detail.contains("didn't catch", ignoreCase = true) ->
                "I didn't catch that. Wait for the listening prompt, then speak a little closer to the phone."
            else -> "Speech recognition failed. Try again. Details: ${detail.take(MAX_CAPTURE_FAILURE_DETAIL_LENGTH)}"
        }
    }

    fun fromCode(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
        SpeechRecognizer.ERROR_CLIENT -> "Recognizer client error."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK -> "Network error (offline recognition unavailable for this language)."
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout."
        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that — try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer is busy."
        SpeechRecognizer.ERROR_SERVER -> "Recognition server error."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "Too many speech requests. Wait a moment and try again."
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "The speech recognition service disconnected."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
            "Android's current speech recognizer doesn't support this language. Choose a supported speech language in Android settings."
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "This speech language is supported but isn't available yet. Download its speech pack in Android settings."
        else -> "Speech recognition error ($code)."
    }

    fun isLanguageFailure(code: Int): Boolean =
        code == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
            code == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE

    private const val MAX_CAPTURE_FAILURE_DETAIL_LENGTH = 160
}

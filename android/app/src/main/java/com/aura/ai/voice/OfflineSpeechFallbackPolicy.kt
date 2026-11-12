package com.aura.ai.voice

import android.speech.SpeechRecognizer

/** Uses the bundled English Vosk model when Android's recognizer cannot serve English dictation. */
internal object OfflineSpeechFallbackPolicy {
    fun supportsLanguage(languageTag: String): Boolean =
        languageTag.trim().substringBefore('-').equals("en", ignoreCase = true)

    /** English has a bundled model, so do not spend extra recognizer turns cycling locales. */
    fun shouldFallbackForLanguageFailure(errorCode: Int, languageTag: String): Boolean =
        supportsLanguage(languageTag) && errorCode in LANGUAGE_FAILURES

    /** Retry the platform recognizer once with generic English before using the smaller offline model. */
    fun shouldTryBaseEnglishLocale(
        errorCode: Int,
        deviceLanguageTag: String,
        currentLanguageTag: String?,
    ): Boolean {
        val regionalTag = deviceLanguageTag.trim()
        return supportsLanguage(regionalTag) &&
            regionalTag.contains('-') &&
            errorCode in LANGUAGE_FAILURES &&
            currentLanguageTag.equals(regionalTag, ignoreCase = true)
    }

    fun shouldFallback(errorCode: Int, languageTag: String): Boolean =
        supportsLanguage(languageTag) && errorCode in setOf(
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
        )

    /** A stalled platform recognizer gets one offline retry for English; do not loop offline timeouts. */
    fun shouldFallbackOnTimeout(languageTag: String, offlineRecognitionStarted: Boolean): Boolean =
        supportsLanguage(languageTag) && !offlineRecognitionStarted

    /** A platform service may finish successfully but return no transcript; retry once with bundled English Vosk. */
    fun shouldFallbackForEmptyResult(
        languageTag: String,
        offlineRecognitionStarted: Boolean,
        resultCount: Int,
    ): Boolean = resultCount == 0 && shouldFallbackOnTimeout(languageTag, offlineRecognitionStarted)

    private val LANGUAGE_FAILURES = setOf(
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
    )
}

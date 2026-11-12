package com.aura.ai.voice

import android.speech.SpeechRecognizer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSpeechFallbackPolicyTest {
    @Test
    fun allowsBundledEnglishFallbackForEnglishRegionalLocalesAndProviderFailures() {
        assertTrue(OfflineSpeechFallbackPolicy.supportsLanguage("en-ZA"))
        assertTrue(OfflineSpeechFallbackPolicy.shouldFallback(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, "en-ZA"))
        assertTrue(OfflineSpeechFallbackPolicy.shouldFallback(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, "en"))
        assertTrue(OfflineSpeechFallbackPolicy.shouldFallback(SpeechRecognizer.ERROR_NETWORK, "en-US"))
        assertTrue(OfflineSpeechFallbackPolicy.shouldFallback(SpeechRecognizer.ERROR_NETWORK_TIMEOUT, "en-GB"))
        assertTrue(OfflineSpeechFallbackPolicy.shouldFallback(SpeechRecognizer.ERROR_NO_MATCH, "en-ZA"))
        assertTrue(OfflineSpeechFallbackPolicy.shouldFallback(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, "en-ZA"))
        assertTrue(OfflineSpeechFallbackPolicy.shouldFallback(SpeechRecognizer.ERROR_SERVER, "en-US"))
        assertTrue(OfflineSpeechFallbackPolicy.shouldFallback(SpeechRecognizer.ERROR_SERVER_DISCONNECTED, "en-GB"))
        assertTrue(OfflineSpeechFallbackPolicy.shouldFallback(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, "en"))
    }

    @Test
    fun languageErrorsSwitchEnglishCaptureToTheBundledModelBeforeLocaleRetries() {
        assertTrue(
            OfflineSpeechFallbackPolicy.shouldFallbackForLanguageFailure(
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                "en-ZA",
            ),
        )
        assertTrue(
            OfflineSpeechFallbackPolicy.shouldFallbackForLanguageFailure(
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                "en-US",
            ),
        )
        assertFalse(
            OfflineSpeechFallbackPolicy.shouldFallbackForLanguageFailure(
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                "af-ZA",
            ),
        )
        assertFalse(
            OfflineSpeechFallbackPolicy.shouldFallbackForLanguageFailure(
                SpeechRecognizer.ERROR_NO_MATCH,
                "en-ZA",
            ),
        )
    }

    @Test
    fun retriesGenericPlatformEnglishOnceBeforeOfflineForAnUnsupportedRegionalLocale() {
        assertTrue(
            OfflineSpeechFallbackPolicy.shouldTryBaseEnglishLocale(
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                deviceLanguageTag = "en-ZA",
                currentLanguageTag = "en-ZA",
            ),
        )
        assertTrue(
            OfflineSpeechFallbackPolicy.shouldTryBaseEnglishLocale(
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                deviceLanguageTag = "en-GB",
                currentLanguageTag = "en-GB",
            ),
        )
        assertFalse(
            OfflineSpeechFallbackPolicy.shouldTryBaseEnglishLocale(
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                deviceLanguageTag = "en-ZA",
                currentLanguageTag = "en",
            ),
        )
        assertFalse(
            OfflineSpeechFallbackPolicy.shouldTryBaseEnglishLocale(
                SpeechRecognizer.ERROR_NO_MATCH,
                deviceLanguageTag = "en-ZA",
                currentLanguageTag = "en-ZA",
            ),
        )
        assertFalse(
            OfflineSpeechFallbackPolicy.shouldTryBaseEnglishLocale(
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                deviceLanguageTag = "af-ZA",
                currentLanguageTag = "af-ZA",
            ),
        )
    }

    @Test
    fun doesNotPretendTheEnglishModelSupportsOtherLanguagesOrUnrelatedErrors() {
        assertFalse(OfflineSpeechFallbackPolicy.supportsLanguage("af-ZA"))
        assertFalse(OfflineSpeechFallbackPolicy.shouldFallback(SpeechRecognizer.ERROR_NETWORK, "af-ZA"))
        assertFalse(OfflineSpeechFallbackPolicy.shouldFallback(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, "en-ZA"))
        assertFalse(OfflineSpeechFallbackPolicy.shouldFallback(SpeechRecognizer.ERROR_AUDIO, "en-ZA"))
    }

    @Test
    fun retriesEnglishWhenPlatformRecognitionStallsButDoesNotLoopOfflineTimeouts() {
        assertTrue(OfflineSpeechFallbackPolicy.shouldFallbackOnTimeout("en-ZA", offlineRecognitionStarted = false))
        assertFalse(OfflineSpeechFallbackPolicy.shouldFallbackOnTimeout("en", offlineRecognitionStarted = true))
        assertFalse(OfflineSpeechFallbackPolicy.shouldFallbackOnTimeout("af-ZA", offlineRecognitionStarted = false))
    }

    @Test
    fun retriesAnEmptyEnglishPlatformResultWithBundledVoskOnce() {
        assertTrue(
            OfflineSpeechFallbackPolicy.shouldFallbackForEmptyResult(
                languageTag = "en-ZA",
                offlineRecognitionStarted = false,
                resultCount = 0,
            ),
        )
        assertFalse(
            OfflineSpeechFallbackPolicy.shouldFallbackForEmptyResult(
                languageTag = "en-ZA",
                offlineRecognitionStarted = false,
                resultCount = 1,
            ),
        )
        assertFalse(
            OfflineSpeechFallbackPolicy.shouldFallbackForEmptyResult(
                languageTag = "en-ZA",
                offlineRecognitionStarted = true,
                resultCount = 0,
            ),
        )
        assertFalse(
            OfflineSpeechFallbackPolicy.shouldFallbackForEmptyResult(
                languageTag = "af-ZA",
                offlineRecognitionStarted = false,
                resultCount = 0,
            ),
        )
    }
}

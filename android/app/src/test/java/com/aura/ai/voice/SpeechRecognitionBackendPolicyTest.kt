package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechRecognitionBackendPolicyTest {
    @Test
    fun prefersOnDeviceRecognitionWhenAndroidSupportsIt() {
        assertEquals(
            SpeechRecognitionBackend.ON_DEVICE,
            SpeechRecognitionBackendPolicy.choose(
                apiLevel = 31,
                onDeviceAvailable = true,
                platformAvailable = true,
                offlineAvailable = true,
            ),
        )
    }

    @Test
    fun olderAndroidUsesTheConfiguredSystemRecognizer() {
        assertEquals(
            SpeechRecognitionBackend.PLATFORM,
            SpeechRecognitionBackendPolicy.choose(
                apiLevel = 30,
                onDeviceAvailable = true,
                platformAvailable = true,
                offlineAvailable = true,
            ),
        )
    }

    @Test
    fun bundledOfflineRecognizerRemainsAvailableWhenAndroidHasNoSpeechService() {
        assertEquals(
            SpeechRecognitionBackend.OFFLINE,
            SpeechRecognitionBackendPolicy.choose(
                apiLevel = 35,
                onDeviceAvailable = false,
                platformAvailable = false,
                offlineAvailable = true,
            ),
        )
    }

    @Test
    fun reportsUnavailableWhenNoBackendCanRecognizeTheDeviceLanguage() {
        assertEquals(
            SpeechRecognitionBackend.UNAVAILABLE,
            SpeechRecognitionBackendPolicy.choose(
                apiLevel = 35,
                onDeviceAvailable = false,
                platformAvailable = false,
                offlineAvailable = false,
            ),
        )
    }
}

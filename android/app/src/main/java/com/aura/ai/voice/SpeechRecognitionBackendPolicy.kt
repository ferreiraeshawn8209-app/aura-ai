package com.aura.ai.voice

/** Chooses a private on-device recognizer when Android provides one. */
internal enum class SpeechRecognitionBackend {
    ON_DEVICE,
    PLATFORM,
    OFFLINE,
    UNAVAILABLE,
}

internal object SpeechRecognitionBackendPolicy {
    private const val ON_DEVICE_API_LEVEL = 31

    fun choose(
        apiLevel: Int,
        onDeviceAvailable: Boolean,
        platformAvailable: Boolean,
        offlineAvailable: Boolean,
    ): SpeechRecognitionBackend = when {
        apiLevel >= ON_DEVICE_API_LEVEL && onDeviceAvailable -> SpeechRecognitionBackend.ON_DEVICE
        platformAvailable -> SpeechRecognitionBackend.PLATFORM
        offlineAvailable -> SpeechRecognitionBackend.OFFLINE
        else -> SpeechRecognitionBackend.UNAVAILABLE
    }
}

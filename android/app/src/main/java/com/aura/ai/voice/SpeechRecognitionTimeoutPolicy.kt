package com.aura.ai.voice

/** Bounds silent or stalled recognizer sessions so hands-free can recover. */
internal object SpeechRecognitionTimeoutPolicy {
    internal enum class Phase {
        LOADING_OFFLINE_MODEL,
        WAITING_FOR_SPEECH,
        SPEAKING,
        WAITING_FOR_FINAL_RESULT,
    }

    internal data class Timeout(
        val delayMs: Long,
        val message: String,
    )

    fun timeoutFor(phase: Phase, noSpeechTimeoutMs: Long? = null): Timeout = when (phase) {
        Phase.LOADING_OFFLINE_MODEL -> Timeout(
            delayMs = OFFLINE_MODEL_LOAD_TIMEOUT_MS,
            message = "Aura's offline speech model took too long to start. Try again.",
        )
        Phase.WAITING_FOR_SPEECH -> Timeout(
            delayMs = noSpeechTimeoutMs?.coerceIn(1L, NO_SPEECH_TIMEOUT_MS) ?: NO_SPEECH_TIMEOUT_MS,
            message = "I didn't hear anything. Try again when you're ready.",
        )
        Phase.SPEAKING -> Timeout(
            delayMs = SPEECH_TIMEOUT_MS,
            message = "I lost the end of that. Try a shorter request.",
        )
        Phase.WAITING_FOR_FINAL_RESULT -> Timeout(
            delayMs = FINAL_RESULT_TIMEOUT_MS,
            message = "I couldn't finish transcribing that. Try again.",
        )
    }

    /** Once speech has ended, a new microphone session cannot transcribe the finished utterance. */
    fun mayRestartWithOfflineCapture(phase: Phase): Boolean = phase != Phase.WAITING_FOR_FINAL_RESULT

    fun mayRestartAfterPlatformError(speechHasEnded: Boolean): Boolean = !speechHasEnded

    private const val NO_SPEECH_TIMEOUT_MS = 15_000L
    private const val OFFLINE_MODEL_LOAD_TIMEOUT_MS = 60_000L
    private const val SPEECH_TIMEOUT_MS = 45_000L
    // Keep a short finalization grace; WakeWordService can use the fullest live
    // partial transcript if Android never delivers its final result.
    private const val FINAL_RESULT_TIMEOUT_MS = 5_000L
}

package com.aura.ai.voice.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class VoiceState {
    INACTIVE,
    STARTING,
    STANDBY,
    WAKE_WORD_DETECTED,
    LISTENING,
    PROCESSING,
    SPEAKING,
    INTERRUPTED,
    ERROR,
}

@Singleton
class VoiceStateManager @Inject constructor() {
    private val _currentState = MutableStateFlow(VoiceState.INACTIVE)
    val currentState: StateFlow<VoiceState> = _currentState.asStateFlow()
    private val _transcriptPreview = MutableStateFlow("")
    val transcriptPreview: StateFlow<String> = _transcriptPreview.asStateFlow()
    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun transitionTo(newState: VoiceState) {
        _currentState.value = newState
    }

    /** Keep wake-session speech feedback transient and in memory only. */
    fun showTranscriptPreview(transcript: String) {
        _transcriptPreview.value = transcript.trim().take(MAX_TRANSCRIPT_PREVIEW_CHARS)
    }

    fun clearTranscriptPreview() {
        _transcriptPreview.value = ""
    }

    fun showError(message: String) {
        _errorMessage.value = message.trim().take(MAX_ERROR_MESSAGE_CHARS).takeIf(String::isNotBlank)
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun getCurrentState(): VoiceState = _currentState.value

    fun isProcessing(): Boolean {
        return getCurrentState() in setOf(
            VoiceState.PROCESSING,
            VoiceState.SPEAKING,
            VoiceState.INTERRUPTED,
        )
    }

    private companion object {
        const val MAX_TRANSCRIPT_PREVIEW_CHARS = 160
        const val MAX_ERROR_MESSAGE_CHARS = 200
    }
}

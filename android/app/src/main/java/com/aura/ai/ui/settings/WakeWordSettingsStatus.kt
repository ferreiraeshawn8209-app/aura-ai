package com.aura.ai.ui.settings

import com.aura.ai.voice.state.VoiceState

internal object WakeWordSettingsStatus {
    fun message(state: VoiceState, errorMessage: String?): String = errorMessage?.takeIf(String::isNotBlank) ?: when (state) {
        VoiceState.INACTIVE -> "The listener is stopped. Resume it while Aura is open."
        VoiceState.STARTING -> "Starting the quiet listener…"
        VoiceState.STANDBY -> "Ready quietly. Say “Yo, yo, yo.”"
        VoiceState.WAKE_WORD_DETECTED -> "Wake phrase heard. Go ahead with your request."
        VoiceState.LISTENING -> "Listening for your request."
        VoiceState.PROCESSING -> "Working on your request."
        VoiceState.SPEAKING -> "Aura is speaking. You can interrupt."
        VoiceState.INTERRUPTED -> "Aura stopped speaking. Go ahead."
        VoiceState.ERROR -> "The listener hit a problem. Resume it to try again."
    }

    fun canResume(state: VoiceState): Boolean =
        state == VoiceState.INACTIVE || state == VoiceState.ERROR
}

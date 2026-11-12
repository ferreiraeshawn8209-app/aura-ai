package com.aura.ai.voice

/** Select the recognizer at a clean conversational turn boundary, never mid-utterance. */
internal object VoiceCommandCapturePolicy {
    fun shouldUsePlatformRecognizerForNextTurn(conversationActive: Boolean): Boolean = conversationActive
}

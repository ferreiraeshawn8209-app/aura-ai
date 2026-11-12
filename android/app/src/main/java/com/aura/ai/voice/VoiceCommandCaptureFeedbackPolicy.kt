package com.aura.ai.voice

/** Keep a failed hands-free capture audible while leaving the detailed error on screen. */
internal object VoiceCommandCaptureFeedbackPolicy {
    const val MESSAGE = "Sorry, I didn't catch that. Please say it again."

    fun shouldSpeak(wakeWordEnabled: Boolean, voiceRepliesEnabled: Boolean): Boolean =
        wakeWordEnabled || voiceRepliesEnabled
}

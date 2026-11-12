package com.aura.ai.voice

/** Prevents late TextToSpeech callbacks from clearing a newer utterance after a stop or flush. */
internal class NativeSpeechPlaybackState {
    private var activeUtteranceId: String? = null
    private var activeText = ""

    @Synchronized
    fun begin(utteranceId: String, text: String) {
        activeUtteranceId = utteranceId
        activeText = text
    }

    @Synchronized
    fun isCurrent(utteranceId: String): Boolean = activeUtteranceId == utteranceId

    /** Returns true only when this callback belongs to the currently active utterance. */
    @Synchronized
    fun finish(utteranceId: String): Boolean {
        if (activeUtteranceId != utteranceId) return false
        activeUtteranceId = null
        activeText = ""
        return true
    }

    @Synchronized
    fun stop() {
        activeUtteranceId = null
        activeText = ""
    }

    @Synchronized
    fun currentText(): String = activeText
}

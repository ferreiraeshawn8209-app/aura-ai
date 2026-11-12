package com.aura.ai.voice

/** Voice-only acknowledgement for actions, plus playback policy shared by the hands-free loop. */
internal object VoiceReplyAcknowledgementPolicy {
    const val MESSAGE = "I'll be back"

    /** Keep the mic closed during the brief pre-action line; final replies support barge-in. */
    fun shouldListenDuringPlayback(isFinalReply: Boolean): Boolean = isFinalReply
}

package com.aura.ai.voice

/** Retries a final answer once unless every queued answer segment completed playback. */
internal object HandsFreeFinalSpeechRecoveryPolicy {
    fun shouldReplay(
        voiceRepliesEnabled: Boolean,
        finalReply: String,
        finalReplyFullyPlayed: Boolean,
        wasInterrupted: Boolean,
    ): Boolean = voiceRepliesEnabled &&
        finalReply.isNotBlank() &&
        !finalReplyFullyPlayed &&
        !wasInterrupted
}

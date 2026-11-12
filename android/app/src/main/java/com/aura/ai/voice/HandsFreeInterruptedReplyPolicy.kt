package com.aura.ai.voice

/** Returns a partial assistant reply only when it was interrupted by a real barge-in. */
internal object HandsFreeInterruptedReplyPolicy {
    fun replyToPersist(
        partialAnswer: String,
        hasPendingBargeIn: Boolean,
        assistantMessagePersisted: Boolean,
    ): String? {
        if (!hasPendingBargeIn || assistantMessagePersisted) return null
        return partialAnswer.trim().takeIf(String::isNotBlank)
    }
}

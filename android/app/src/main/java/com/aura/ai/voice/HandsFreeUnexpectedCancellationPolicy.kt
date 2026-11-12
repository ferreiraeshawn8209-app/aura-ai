package com.aura.ai.voice

/** Turns an unrequested voice-turn cancellation into a clear, spoken recovery instead of silence. */
internal object HandsFreeUnexpectedCancellationPolicy {
    fun shouldRecover(
        serviceDestroyed: Boolean,
        stopRequestedAfterCurrentTurn: Boolean,
        userInterrupted: Boolean,
    ): Boolean = !serviceDestroyed && !stopRequestedAfterCurrentTurn && !userInterrupted

    fun reply(partialReply: String, finalAnswerReceived: Boolean): String {
        val partial = partialReply.trim()
        if (finalAnswerReceived && partial.isNotBlank()) return partial
        if (partial.isBlank()) return "Aura's response was cut off before it finished. Please ask again."
        return "$partial\n\n${HandsFreeReplyFailurePolicy.INCOMPLETE_NOTICE}"
    }
}

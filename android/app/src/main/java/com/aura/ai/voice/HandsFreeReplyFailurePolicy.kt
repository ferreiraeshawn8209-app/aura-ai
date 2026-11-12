package com.aura.ai.voice

/** Keeps a streamed partial answer from sounding like a completed response after failure. */
internal object HandsFreeReplyFailurePolicy {
    const val INCOMPLETE_NOTICE = "I couldn't finish or verify that request."

    fun reply(partialReply: String, failureMessage: String?): String {
        val partial = partialReply.trim()
        val failure = failureMessage?.trim().orEmpty()
        return when {
            failure.isBlank() -> partial
            partial.isBlank() -> failure
            else -> "$partial\n\n$INCOMPLETE_NOTICE"
        }
    }
}

package com.aura.ai.voice

/** Keeps failure of the user's one selected voice visible without silently changing speakers. */
internal object SpeechOutputFallbackPolicy {
    /**
     * When the selected network voice fails, the phone's own engine reads the same reply. This
     * note tells the owner about the voice change without repeating the provider error in chat.
     */
    fun phoneVoiceFallback(): String =
        "The selected voice could not speak, so the phone's voice read the reply."

    /** Both the selected voice and the phone voice failed; provider detail stays in Settings. */
    fun bothVoicesFailed(): String =
        "Aura couldn't speak this reply. Check Voice output in Aura Settings."

    fun selectedVoiceFailure(failure: String?): String {
        val detail = failure?.trim()?.trimEnd('.', '!', '?', ' ')
            ?.takeIf(String::isNotBlank)
            ?: "The selected Austrian voice is unavailable"
        return "$detail. No alternate voice was used. Check the selected voice's connection and try again."
    }
}

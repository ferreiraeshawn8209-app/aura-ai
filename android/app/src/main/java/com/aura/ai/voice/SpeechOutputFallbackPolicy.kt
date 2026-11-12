package com.aura.ai.voice

/** Keeps failure of the user's one selected voice visible without silently changing speakers. */
internal object SpeechOutputFallbackPolicy {
    fun selectedVoiceFailure(failure: String?): String {
        val detail = failure?.trim()?.trimEnd('.', '!', '?', ' ')
            ?.takeIf(String::isNotBlank)
            ?: "The selected Austrian voice is unavailable"
        return "$detail. No alternate voice was used. Check the selected voice's connection and try again."
    }
}

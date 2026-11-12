package com.aura.ai.voice

internal object HandsFreeSpeechOutputPolicy {
    fun failureMessage(
        detail: String?,
        playbackCompleted: Boolean = false,
        wasInterrupted: Boolean = false,
    ): String? {
        if (playbackCompleted || wasInterrupted) return null
        return detail
            ?.trim()
            ?.takeIf(String::isNotBlank)
            ?.let { "Aura couldn't speak the reply. $it" }
    }
}

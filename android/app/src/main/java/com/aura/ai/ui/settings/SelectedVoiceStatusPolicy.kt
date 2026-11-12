package com.aura.ai.ui.settings

/** Keeps the Settings summary honest when a saved voice cannot currently be loaded. */
internal object SelectedVoiceStatusPolicy {
    fun describe(
        selectedVoiceId: String,
        loadedVoiceLabel: String?,
        elevenLabsKeyConfigured: Boolean,
    ): String {
        if (selectedVoiceId.isBlank()) return loadedVoiceLabel ?: "System default"
        if (!loadedVoiceLabel.isNullOrBlank()) return loadedVoiceLabel

        return when {
            selectedVoiceId.startsWith("elevenlabs:") && !elevenLabsKeyConfigured ->
                "ElevenLabs voice unavailable: no key is saved on this phone; replies use the phone voice"
            selectedVoiceId.startsWith("elevenlabs:") ->
                "ElevenLabs voice not loaded on this phone; reload saved voices to verify it"
            else -> "Saved phone voice unavailable; using the system default"
        }
    }
}

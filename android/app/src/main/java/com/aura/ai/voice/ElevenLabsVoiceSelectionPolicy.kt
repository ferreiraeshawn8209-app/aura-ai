package com.aura.ai.voice

/** Select a saved Austrian voice without silently substituting an unrelated voice. */
internal object ElevenLabsVoiceSelectionPolicy {
    fun resolve(
        voices: List<ElevenLabsVoice>,
        selectedVoiceId: String,
        preferredAustrianStyle: AustrianVoiceDesignStyle = AustrianVoiceDesignStyle.CINEMATIC,
    ): String? {
        if (voices.isEmpty()) return null

        val availableIds = voices.mapTo(mutableSetOf()) { ELEVENLABS_PREFIX + it.id }
        if (selectedVoiceId in availableIds) return selectedVoiceId
        if (selectedVoiceId.isNotBlank() && !selectedVoiceId.startsWith(ELEVENLABS_PREFIX)) return null

        val preferredStyleVoiceId = AustrianVoiceStyleSelectionPolicy.elevenLabsVoiceId(voices, preferredAustrianStyle)
        val preferred = voices.firstOrNull { it.id == preferredStyleVoiceId } ?: voices.firstOrNull {
            it.gender.equals("male", ignoreCase = true) &&
                it.accent.orEmpty().contains("Austrian", ignoreCase = true) &&
                it.name.contains("cinematic", ignoreCase = true) &&
                it.name.contains("deep", ignoreCase = true)
        } ?: voices.firstOrNull {
            it.gender.equals("male", ignoreCase = true) &&
                it.accent.orEmpty().contains("Austrian", ignoreCase = true)
        } ?: return null

        return ELEVENLABS_PREFIX + preferred.id
    }

    private const val ELEVENLABS_PREFIX = "elevenlabs:"
}

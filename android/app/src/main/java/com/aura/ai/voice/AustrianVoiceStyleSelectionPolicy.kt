package com.aura.ai.voice

/** Find a saved ElevenLabs voice matching the selected Austrian style. */
internal object AustrianVoiceStyleSelectionPolicy {
    fun elevenLabsVoiceId(
        voices: List<ElevenLabsVoice>,
        style: AustrianVoiceDesignStyle,
    ): String? = voices.firstOrNull { voice ->
        matchesStyle(
            name = voice.name,
            gender = voice.gender,
            accent = voice.accent,
            style = style,
        )
    }?.id

    fun speechOptionId(
        voices: List<SpeechVoiceOption>,
        style: AustrianVoiceDesignStyle,
    ): String? = voices.firstOrNull { voice ->
        voice.id.startsWith(ELEVENLABS_PREFIX) && matchesStyle(
            name = voice.label,
            gender = voice.gender,
            accent = voice.label,
            style = style,
        )
    }?.id

    private fun matchesStyle(
        name: String,
        gender: String?,
        accent: String?,
        style: AustrianVoiceDesignStyle,
    ): Boolean {
        if (!gender.equals("male", ignoreCase = true)) return false
        if (!accent.orEmpty().contains("Austrian", ignoreCase = true) &&
            !name.contains("Austrian", ignoreCase = true)
        ) return false

        return when (style) {
            AustrianVoiceDesignStyle.CINEMATIC ->
                name.contains("cinematic", ignoreCase = true) && name.contains("deep", ignoreCase = true)
            AustrianVoiceDesignStyle.WARM ->
                name.contains("warm", ignoreCase = true) && name.contains("conversational", ignoreCase = true)
            AustrianVoiceDesignStyle.RASPY ->
                name.contains("raspy", ignoreCase = true) || name.contains("gravelly", ignoreCase = true)
        }
    }

    private const val ELEVENLABS_PREFIX = "elevenlabs:"
}

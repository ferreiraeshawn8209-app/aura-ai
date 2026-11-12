package com.aura.ai.voice

/** Applies the user's explicit gender choice to a voice when its engine metadata is missing or wrong. */
internal object SpeechVoiceGenderOverridePolicy {
    fun apply(voice: SpeechVoiceOption, overrides: Map<String, String>): SpeechVoiceOption {
        val gender = overrides[voice.id]?.trim()?.lowercase()?.takeIf { it == "male" || it == "female" }
            ?: return voice
        val typeLabel = if (gender == "male") "Male voice" else "Female voice"
        val details = voice.label.substringAfter(" · ", voice.label)
        return voice.copy(label = "$typeLabel · $details", gender = gender)
    }
}

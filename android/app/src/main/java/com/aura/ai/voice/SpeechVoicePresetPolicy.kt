package com.aura.ai.voice

/** Keeps an explicitly selected masculine voice when applying the deeper voice preset. */
internal object SpeechVoicePresetPolicy {
    fun deeperVoiceId(availableVoices: List<SpeechVoiceOption>, selectedVoiceId: String): String {
        val selectedMaleVoice = availableVoices.firstOrNull {
            it.id == selectedVoiceId && it.gender.equals("male", ignoreCase = true)
        }
        return selectedMaleVoice?.id
            ?: availableVoices.firstOrNull { it.gender.equals("male", ignoreCase = true) }?.id.orEmpty()
    }
}

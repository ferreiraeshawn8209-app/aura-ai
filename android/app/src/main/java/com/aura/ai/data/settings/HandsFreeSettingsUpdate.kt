package com.aura.ai.data.settings

import androidx.datastore.preferences.core.MutablePreferences

/** Keeps hands-free mode audible regardless of which app entry point enabled it. */
internal object HandsFreeSettingsUpdate {
    fun apply(preferences: MutablePreferences, enabled: Boolean) {
        preferences[WAKE_WORD_ENABLED_KEY] = enabled
        if (enabled) preferences[SettingsRepository.Keys.VOICE] = true
    }

    fun setVoiceReplies(preferences: MutablePreferences, enabled: Boolean) {
        val handsFreeEnabled = preferences[WAKE_WORD_ENABLED_KEY] ?: false
        preferences[SettingsRepository.Keys.VOICE] = enabled || handsFreeEnabled
    }
}

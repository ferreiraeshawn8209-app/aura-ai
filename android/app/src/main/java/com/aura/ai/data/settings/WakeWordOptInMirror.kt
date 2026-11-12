package com.aura.ai.data.settings

import android.content.Context

/**
 * Mirrors only the user's wake-listening opt-in into device-protected storage.
 * A boot/update receiver can then decide whether to show a resume prompt before
 * credential-encrypted settings are available, without opening the microphone.
 */
internal object WakeWordOptInMirror {
    private const val PREFERENCES_NAME = "aura_wake_word_state"
    private const val ENABLED_KEY = "enabled"

    fun isEnabled(context: Context): Boolean = preferences(context).getBoolean(ENABLED_KEY, false)

    fun write(context: Context, enabled: Boolean): Boolean {
        val prefs = preferences(context)
        if (prefs.contains(ENABLED_KEY) && prefs.getBoolean(ENABLED_KEY, false) == enabled) return true
        return runCatching { prefs.edit().putBoolean(ENABLED_KEY, enabled).commit() }.getOrDefault(false)
    }

    private fun preferences(context: Context) = context.applicationContext
        .createDeviceProtectedStorageContext()
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
}

/** Never read credential-encrypted settings while the user remains locked. */
internal object WakeWordOptInPolicy {
    fun resolve(
        userUnlocked: Boolean,
        credentialStoredSetting: Boolean?,
        deviceProtectedSetting: Boolean,
    ): Boolean = if (userUnlocked) credentialStoredSetting ?: deviceProtectedSetting else deviceProtectedSetting
}

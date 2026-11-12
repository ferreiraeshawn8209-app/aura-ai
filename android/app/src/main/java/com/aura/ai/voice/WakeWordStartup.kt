package com.aura.ai.voice

/** The microphone service may only be restored when the user enabled it and Android permission is present. */
internal object WakeWordStartup {
    fun shouldStart(
        wakeWordEnabled: Boolean,
        microphonePermissionGranted: Boolean,
        activityVisible: Boolean = true,
    ): Boolean = wakeWordEnabled && microphonePermissionGranted && activityVisible
}

internal const val WAKE_WORD_RESUME_NOTIFICATION_ID = 4243

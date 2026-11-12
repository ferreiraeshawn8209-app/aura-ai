package com.aura.ai.voice

import com.aura.ai.voice.state.VoiceState

/** Restarts hands-free listening when a user restores microphone access in Android settings. */
internal object WakeWordPermissionRecovery {
    fun shouldEnableAfterSettingsReturn(
        handsFreeEnableWasRequested: Boolean,
        wakeWordEnabled: Boolean,
        microphonePermissionIsGranted: Boolean,
    ): Boolean = handsFreeEnableWasRequested && !wakeWordEnabled && microphonePermissionIsGranted

    fun shouldRestart(
        wakeWordEnabled: Boolean,
        microphonePermissionWasGranted: Boolean,
        microphonePermissionIsGranted: Boolean,
    ): Boolean =
        wakeWordEnabled && !microphonePermissionWasGranted && microphonePermissionIsGranted

    /** Resume only an opted-in listener when Aura returns to the foreground and the service is inactive. */
    fun shouldResumeOptedInListener(
        wakeWordEnabled: Boolean,
        microphonePermissionIsGranted: Boolean,
        voiceState: VoiceState,
    ): Boolean =
        wakeWordEnabled && microphonePermissionIsGranted &&
            (voiceState == VoiceState.INACTIVE || voiceState == VoiceState.ERROR)
}

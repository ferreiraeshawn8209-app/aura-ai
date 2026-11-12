package com.aura.ai.voice

/** Shows a recovery route after a denied request, even if the feature switch stayed off. */
internal object WakeWordPermissionActionPolicy {
    fun shouldOfferSettings(
        wakeWordEnabled: Boolean,
        microphonePermissionGranted: Boolean,
        microphonePermissionWasJustDenied: Boolean,
    ): Boolean = !microphonePermissionGranted && (wakeWordEnabled || microphonePermissionWasJustDenied)
}

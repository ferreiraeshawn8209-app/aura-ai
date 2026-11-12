package com.aura.ai.voice

/** Keeps CPU awake only for an opted-in microphone foreground service. */
internal object WakeWordCpuWakeLockPolicy {
    /** Bounded lease for screen-off microphone capture; renewed while the foreground service is active. */
    const val LEASE_DURATION_MS = 10 * 60_000L
    const val RENEWAL_INTERVAL_MS = 5 * 60_000L

    fun shouldHold(
        foregroundServiceStarted: Boolean,
        wakeWordEnabled: Boolean,
        microphonePermissionGranted: Boolean,
    ): Boolean = foregroundServiceStarted && wakeWordEnabled && microphonePermissionGranted

    fun shouldRenew(serviceDestroyed: Boolean, wakeLockExists: Boolean): Boolean =
        !serviceDestroyed && wakeLockExists
}

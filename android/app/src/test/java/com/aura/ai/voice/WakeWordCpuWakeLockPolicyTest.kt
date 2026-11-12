package com.aura.ai.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordCpuWakeLockPolicyTest {
    @Test
    fun holdsCpuAwakeOnlyForAnOptedInForegroundMicrophoneService() {
        assertTrue(WakeWordCpuWakeLockPolicy.shouldHold(
            foregroundServiceStarted = true,
            wakeWordEnabled = true,
            microphonePermissionGranted = true,
        ))
    }

    @Test
    fun doesNotHoldCpuAwakeWhenHandsFreeIsOff() {
        assertFalse(WakeWordCpuWakeLockPolicy.shouldHold(true, false, true))
    }

    @Test
    fun doesNotHoldCpuAwakeWithoutMicrophonePermission() {
        assertFalse(WakeWordCpuWakeLockPolicy.shouldHold(true, true, false))
    }

    @Test
    fun doesNotHoldCpuAwakeWithoutForegroundService() {
        assertFalse(WakeWordCpuWakeLockPolicy.shouldHold(false, true, true))
    }

    @Test
    fun wakeLockLeaseIsBoundedAndRenewedBeforeItExpires() {
        assertTrue(WakeWordCpuWakeLockPolicy.LEASE_DURATION_MS > 0)
        assertTrue(WakeWordCpuWakeLockPolicy.RENEWAL_INTERVAL_MS > 0)
        assertTrue(WakeWordCpuWakeLockPolicy.RENEWAL_INTERVAL_MS < WakeWordCpuWakeLockPolicy.LEASE_DURATION_MS)
    }

    @Test
    fun onlySchedulesRenewalWhileServiceIsAliveAndWakeLockExists() {
        assertTrue(WakeWordCpuWakeLockPolicy.shouldRenew(serviceDestroyed = false, wakeLockExists = true))
        assertFalse(WakeWordCpuWakeLockPolicy.shouldRenew(serviceDestroyed = true, wakeLockExists = true))
        assertFalse(WakeWordCpuWakeLockPolicy.shouldRenew(serviceDestroyed = false, wakeLockExists = false))
    }
}

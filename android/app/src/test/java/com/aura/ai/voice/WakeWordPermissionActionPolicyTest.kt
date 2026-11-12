package com.aura.ai.voice

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WakeWordPermissionActionPolicyTest {
    @Test
    fun showsSettingsActionAfterTheFirstDeniedAttemptEvenWhenSwitchStayedOff() {
        assertTrue(
            WakeWordPermissionActionPolicy.shouldOfferSettings(
                wakeWordEnabled = false,
                microphonePermissionGranted = false,
                microphonePermissionWasJustDenied = true,
            ),
        )
    }

    @Test
    fun showsSettingsActionWhenPermissionIsRevokedWhileWakeWordIsEnabled() {
        assertTrue(
            WakeWordPermissionActionPolicy.shouldOfferSettings(
                wakeWordEnabled = true,
                microphonePermissionGranted = false,
                microphonePermissionWasJustDenied = false,
            ),
        )
    }

    @Test
    fun hidesSettingsActionWhenPermissionIsGrantedOrNeverRequested() {
        assertFalse(
            WakeWordPermissionActionPolicy.shouldOfferSettings(
                wakeWordEnabled = false,
                microphonePermissionGranted = false,
                microphonePermissionWasJustDenied = false,
            ),
        )
        assertFalse(
            WakeWordPermissionActionPolicy.shouldOfferSettings(
                wakeWordEnabled = false,
                microphonePermissionGranted = true,
                microphonePermissionWasJustDenied = true,
            ),
        )
    }
}

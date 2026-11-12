package com.aura.ai.data.settings

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WakeWordOptInPolicyTest {
    @Test
    fun lockedUserOnlyUsesTheDeviceProtectedOptIn() {
        assertTrue(
            WakeWordOptInPolicy.resolve(
                userUnlocked = false,
                credentialStoredSetting = true,
                deviceProtectedSetting = true,
            ),
        )
        assertFalse(
            WakeWordOptInPolicy.resolve(
                userUnlocked = false,
                credentialStoredSetting = true,
                deviceProtectedSetting = false,
            ),
        )
    }

    @Test
    fun unlockedUserPrefersSavedSettingAndUsesMirrorForLegacyInstall() {
        assertFalse(
            WakeWordOptInPolicy.resolve(
                userUnlocked = true,
                credentialStoredSetting = false,
                deviceProtectedSetting = true,
            ),
        )
        assertTrue(
            WakeWordOptInPolicy.resolve(
                userUnlocked = true,
                credentialStoredSetting = null,
                deviceProtectedSetting = true,
            ),
        )
    }
}

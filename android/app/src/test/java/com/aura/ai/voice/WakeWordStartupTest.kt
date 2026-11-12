package com.aura.ai.voice

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WakeWordStartupTest {
    @Test
    fun startsOnlyWhenEnabledAndMicrophonePermissionIsGranted() {
        assertTrue(WakeWordStartup.shouldStart(wakeWordEnabled = true, microphonePermissionGranted = true))
        assertFalse(WakeWordStartup.shouldStart(wakeWordEnabled = false, microphonePermissionGranted = true))
        assertFalse(WakeWordStartup.shouldStart(wakeWordEnabled = true, microphonePermissionGranted = false))
        assertFalse(
            WakeWordStartup.shouldStart(
                wakeWordEnabled = true,
                microphonePermissionGranted = true,
                activityVisible = false,
            ),
        )
    }
}

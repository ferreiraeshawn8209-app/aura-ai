package com.aura.ai.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WakeWordBootPolicyTest {
    @Test
    fun notifiesOnlyWhenWakeWordAndNotificationsAreEnabled() {
        assertTrue(WakeWordBootPolicy.shouldNotify(wakeWordEnabled = true, notificationsEnabled = true))
        assertFalse(WakeWordBootPolicy.shouldNotify(wakeWordEnabled = false, notificationsEnabled = true))
        assertFalse(WakeWordBootPolicy.shouldNotify(wakeWordEnabled = true, notificationsEnabled = false))
    }

    @Test
    fun appUpdatePromptsUserToResumeTheMicrophoneListener() {
        assertEquals(
            "Tap to resume Yo, yo, yo after Aura updated.",
            WakeWordBootPolicy.resumeMessage(WakeWordResumeReason.APP_UPDATED, microphoneGranted = true),
        )
    }

    @Test
    fun missingMicrophonePermissionGetsAnActionableResumeMessage() {
        assertEquals(
            "Tap Aura, then allow microphone access to use the wake phrase again.",
            WakeWordBootPolicy.resumeMessage(WakeWordResumeReason.PHONE_RESTART, microphoneGranted = false),
        )
    }
}

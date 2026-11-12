package com.aura.ai.voice

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.aura.ai.voice.state.VoiceState

class WakeWordPermissionRecoveryTest {
    @Test
    fun resumesAnExplicitHandsFreeRequestAfterSettingsGrant() {
        assertTrue(
            WakeWordPermissionRecovery.shouldEnableAfterSettingsReturn(
                handsFreeEnableWasRequested = true,
                wakeWordEnabled = false,
                microphonePermissionIsGranted = true,
            ),
        )
    }

    @Test
    fun doesNotResumeWithoutAnExplicitRequestOrWithoutPermission() {
        assertFalse(
            WakeWordPermissionRecovery.shouldEnableAfterSettingsReturn(
                handsFreeEnableWasRequested = false,
                wakeWordEnabled = false,
                microphonePermissionIsGranted = true,
            ),
        )
        assertFalse(
            WakeWordPermissionRecovery.shouldEnableAfterSettingsReturn(
                handsFreeEnableWasRequested = true,
                wakeWordEnabled = false,
                microphonePermissionIsGranted = false,
            ),
        )
        assertFalse(
            WakeWordPermissionRecovery.shouldEnableAfterSettingsReturn(
                handsFreeEnableWasRequested = true,
                wakeWordEnabled = true,
                microphonePermissionIsGranted = true,
            ),
        )
    }

    @Test
    fun restoresEnabledWakeListenerWhenPermissionReturns() {
        assertTrue(
            WakeWordPermissionRecovery.shouldRestart(
                wakeWordEnabled = true,
                microphonePermissionWasGranted = false,
                microphonePermissionIsGranted = true,
            ),
        )
    }

    @Test
    fun doesNotStartWakeListenerWhenUserHasDisabledIt() {
        assertFalse(
            WakeWordPermissionRecovery.shouldRestart(
                wakeWordEnabled = false,
                microphonePermissionWasGranted = false,
                microphonePermissionIsGranted = true,
            ),
        )
    }

    @Test
    fun doesNotRestartWithoutPermissionTransition() {
        assertFalse(
            WakeWordPermissionRecovery.shouldRestart(
                wakeWordEnabled = true,
                microphonePermissionWasGranted = true,
                microphonePermissionIsGranted = true,
            ),
        )
        assertFalse(
            WakeWordPermissionRecovery.shouldRestart(
                wakeWordEnabled = true,
                microphonePermissionWasGranted = false,
                microphonePermissionIsGranted = false,
            ),
        )
    }

    @Test
    fun resumesPreviouslyEnabledListenerWhenAuraReturnsToForeground() {
        assertTrue(
            WakeWordPermissionRecovery.shouldResumeOptedInListener(
                wakeWordEnabled = true,
                microphonePermissionIsGranted = true,
                voiceState = VoiceState.INACTIVE,
            ),
        )
        assertTrue(
            WakeWordPermissionRecovery.shouldResumeOptedInListener(
                wakeWordEnabled = true,
                microphonePermissionIsGranted = true,
                voiceState = VoiceState.ERROR,
            ),
        )
    }

    @Test
    fun doesNotAutoEnableHandsFreeOrRestartAnActiveListener() {
        assertFalse(
            WakeWordPermissionRecovery.shouldResumeOptedInListener(
                wakeWordEnabled = false,
                microphonePermissionIsGranted = true,
                voiceState = VoiceState.INACTIVE,
            ),
        )
        assertFalse(
            WakeWordPermissionRecovery.shouldResumeOptedInListener(
                wakeWordEnabled = true,
                microphonePermissionIsGranted = false,
                voiceState = VoiceState.INACTIVE,
            ),
        )
        assertFalse(
            WakeWordPermissionRecovery.shouldResumeOptedInListener(
                wakeWordEnabled = true,
                microphonePermissionIsGranted = true,
                voiceState = VoiceState.STANDBY,
            ),
        )
    }
}

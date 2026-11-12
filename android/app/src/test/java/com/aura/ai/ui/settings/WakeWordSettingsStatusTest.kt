package com.aura.ai.ui.settings

import com.aura.ai.voice.state.VoiceState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WakeWordSettingsStatusTest {
    @Test
    fun inactiveAndErrorStatesOfferResume() {
        assertTrue(WakeWordSettingsStatus.canResume(VoiceState.INACTIVE))
        assertTrue(WakeWordSettingsStatus.canResume(VoiceState.ERROR))
        assertFalse(WakeWordSettingsStatus.canResume(VoiceState.STANDBY))
        assertFalse(WakeWordSettingsStatus.canResume(VoiceState.LISTENING))
    }

    @Test
    fun standbyStatusConfirmsThatTheListenerIsReady() {
        assertEquals(
            "Ready quietly. Say “Yo, yo, yo.”",
            WakeWordSettingsStatus.message(VoiceState.STANDBY, null),
        )
    }

    @Test
    fun errorStatusShowsTheServiceErrorWhenAvailable() {
        assertEquals(
            "Android could not start the microphone service.",
            WakeWordSettingsStatus.message(
                VoiceState.ERROR,
                "Android could not start the microphone service.",
            ),
        )
    }

    @Test
    fun captureErrorRemainsVisibleAfterTheListenerReturnsToListening() {
        assertEquals(
            "I didn't catch that. Say your request again.",
            WakeWordSettingsStatus.message(
                VoiceState.LISTENING,
                "I didn't catch that. Say your request again.",
            ),
        )
    }

    @Test
    fun blankErrorDoesNotHideTheCurrentListenerState() {
        assertEquals("Starting the quiet listener…", WakeWordSettingsStatus.message(VoiceState.STARTING, "   "))
    }
}

package com.aura.ai.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectedVoiceStatusPolicyTest {
    @Test
    fun usesLoadedVoiceLabelWhenSelectionIsAvailable() {
        assertEquals(
            "Male · Austrian German · Aura Austrian Male · Cinematic Deep 1",
            SelectedVoiceStatusPolicy.describe(
                selectedVoiceId = "elevenlabs:voice-1",
                loadedVoiceLabel = "Male · Austrian German · Aura Austrian Male · Cinematic Deep 1",
                elevenLabsKeyConfigured = true,
            ),
        )
    }

    @Test
    fun explainsPhoneFallbackWhenElevenLabsKeyIsMissing() {
        assertEquals(
            "ElevenLabs voice unavailable: no key is saved on this phone; replies use the phone voice",
            SelectedVoiceStatusPolicy.describe("elevenlabs:voice-1", null, false),
        )
    }

    @Test
    fun asksToReloadWhenElevenLabsVoiceIsNotInLoadedList() {
        assertEquals(
            "ElevenLabs voice not loaded on this phone; reload saved voices to verify it",
            SelectedVoiceStatusPolicy.describe("elevenlabs:voice-1", null, true),
        )
    }

    @Test
    fun labelsSystemDefaultForBlankSelection() {
        assertEquals(
            "System default",
            SelectedVoiceStatusPolicy.describe("", null, false),
        )
    }

    @Test
    fun reportsMissingSavedDeviceVoice() {
        assertEquals(
            "Saved phone voice unavailable; using the system default",
            SelectedVoiceStatusPolicy.describe("com.android.tts/voice-1", null, false),
        )
    }
}

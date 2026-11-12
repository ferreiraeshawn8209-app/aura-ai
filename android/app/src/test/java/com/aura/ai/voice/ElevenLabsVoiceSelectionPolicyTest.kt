package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ElevenLabsVoiceSelectionPolicyTest {
    @Test
    fun keepsAnAvailableExplicitElevenLabsChoice() {
        val voices = listOf(
            ElevenLabsVoice("austrian", "Aura Austrian", "male", "personal", "Austrian German"),
            ElevenLabsVoice("chosen", "Chosen voice", "female", "personal"),
        )

        assertEquals("elevenlabs:chosen", ElevenLabsVoiceSelectionPolicy.resolve(voices, "elevenlabs:chosen"))
    }

    @Test
    fun prefersAustrianMaleWhenNoVoiceHasBeenChosen() {
        val voices = listOf(
            ElevenLabsVoice("female", "Female voice", "female", "personal"),
            ElevenLabsVoice("male", "Male voice", "male", "personal", "Austrian German"),
        )

        assertEquals("elevenlabs:male", ElevenLabsVoiceSelectionPolicy.resolve(voices, ""))
    }

    @Test
    fun prefersCinematicDeepAustrianMaleBeforeOtherAustrianStyles() {
        val voices = listOf(
            ElevenLabsVoice("warm", "Aura Austrian Male · Warm Conversational 1", "male", "generated", "Austrian German"),
            ElevenLabsVoice("raspy", "Aura Austrian Male · Raspy Gravelly 1", "male", "generated", "Austrian German"),
            ElevenLabsVoice("deep", "Aura Austrian Male · Cinematic Deep 1", "male", "generated", "Austrian German"),
        )

        assertEquals("elevenlabs:deep", ElevenLabsVoiceSelectionPolicy.resolve(voices, ""))
    }

    @Test
    fun respectsTheSavedAustrianStyleWhenChoosingAnInitialVoice() {
        val voices = listOf(
            ElevenLabsVoice("deep", "Aura Austrian Male · Cinematic Deep 1", "male", "generated", "Austrian German"),
            ElevenLabsVoice("warm", "Aura Austrian Male · Warm Conversational 1", "male", "generated", "Austrian German"),
            ElevenLabsVoice("raspy", "Aura Austrian Male · Raspy Gravelly 1", "male", "generated", "Austrian German"),
        )

        assertEquals(
            "elevenlabs:warm",
            ElevenLabsVoiceSelectionPolicy.resolve(voices, "", AustrianVoiceDesignStyle.WARM),
        )
    }

    @Test
    fun doesNotSubstituteNonAustrianVoicesWhenAustrianVoiceIsMissing() {
        val maleVoices = listOf(
            ElevenLabsVoice("one", "Male one", "male", "personal"),
            ElevenLabsVoice("two", "Male two", "male", "personal"),
        )
        val allFemale = listOf(ElevenLabsVoice("only", "Female", "female", "personal"))

        assertNull(ElevenLabsVoiceSelectionPolicy.resolve(maleVoices, ""))
        assertNull(ElevenLabsVoiceSelectionPolicy.resolve(allFemale, ""))
    }

    @Test
    fun doesNotReplaceAnExplicitPhoneVoice() {
        val voices = listOf(ElevenLabsVoice("austrian", "Aura Austrian", "male", "personal", "Austrian German"))

        assertNull(ElevenLabsVoiceSelectionPolicy.resolve(voices, "android-local-voice"))
    }
}

package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AustrianVoiceStyleSelectionPolicyTest {
    @Test
    fun resolvesEachAustrianStyleToItsSavedMaleVoice() {
        val voices = listOf(
            ElevenLabsVoice("warm", "Aura Austrian Male · Warm Conversational 1", "male", "generated", "Austrian German"),
            ElevenLabsVoice("raspy", "Aura Austrian Male · Raspy Gravelly 1", "male", "generated", "Austrian German"),
            ElevenLabsVoice("deep", "Aura Austrian Male · Cinematic Deep 1", "male", "generated", "Austrian German"),
        )

        assertEquals("deep", AustrianVoiceStyleSelectionPolicy.elevenLabsVoiceId(voices, AustrianVoiceDesignStyle.CINEMATIC))
        assertEquals("warm", AustrianVoiceStyleSelectionPolicy.elevenLabsVoiceId(voices, AustrianVoiceDesignStyle.WARM))
        assertEquals("raspy", AustrianVoiceStyleSelectionPolicy.elevenLabsVoiceId(voices, AustrianVoiceDesignStyle.RASPY))
    }

    @Test
    fun doesNotSelectFemaleNonAustrianOrUnmatchedVoicesAsAStyle() {
        val voices = listOf(
            ElevenLabsVoice("female", "Aura Austrian Female · Cinematic Deep", "female", "generated", "Austrian German"),
            ElevenLabsVoice("male", "Cinematic Deep Male", "male", "generated", "American"),
        )

        assertNull(AustrianVoiceStyleSelectionPolicy.elevenLabsVoiceId(voices, AustrianVoiceDesignStyle.CINEMATIC))
    }

    @Test
    fun resolvesTheSelectableSpeechOptionIdForTheMatchingStyle() {
        val voices = listOf(
            SpeechVoiceOption(
                id = "elevenlabs:warm",
                label = "Male voice · Austrian German · Aura Austrian Male · Warm Conversational 1 · ElevenLabs",
                requiresNetwork = true,
                gender = "male",
            ),
        )

        assertEquals("elevenlabs:warm", AustrianVoiceStyleSelectionPolicy.speechOptionId(voices, AustrianVoiceDesignStyle.WARM))
        assertNull(AustrianVoiceStyleSelectionPolicy.speechOptionId(voices, AustrianVoiceDesignStyle.RASPY))
    }
}

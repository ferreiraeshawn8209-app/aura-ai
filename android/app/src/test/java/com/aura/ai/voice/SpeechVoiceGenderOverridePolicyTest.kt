package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SpeechVoiceGenderOverridePolicyTest {
    @Test
    fun appliesManualGenderAndUpdatesTheDisplayedVoiceType() {
        val voice = SpeechVoiceOption(
            id = "phone-voice-opaque",
            label = "Voice type unknown · Voice 2 · English (United States)",
            requiresNetwork = false,
        )

        val result = SpeechVoiceGenderOverridePolicy.apply(voice, mapOf(voice.id to "female"))

        assertEquals("female", result.gender)
        assertEquals("Female voice · Voice 2 · English (United States)", result.label)
        assertEquals(voice.id, result.id)
    }

    @Test
    fun ignoresMissingAndInvalidOverrides() {
        val voice = SpeechVoiceOption("voice", "Voice type unknown · Voice 1", false)

        assertSame(voice, SpeechVoiceGenderOverridePolicy.apply(voice, emptyMap()))
        assertSame(voice, SpeechVoiceGenderOverridePolicy.apply(voice, mapOf("voice" to "other")))
    }
}

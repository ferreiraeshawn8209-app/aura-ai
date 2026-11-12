package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechVoicePresetPolicyTest {
    private val voices = listOf(
        SpeechVoiceOption("", "System default", false),
        SpeechVoiceOption("phone-male", "Male voice · Local voice", false, "male"),
        SpeechVoiceOption("elevenlabs:custom", "Male voice · Custom narrator", true, "male"),
        SpeechVoiceOption("phone-female", "Female voice · Local voice", false, "female"),
    )

    @Test
    fun keepsTheSelectedCustomMaleVoice() {
        assertEquals(
            "elevenlabs:custom",
            SpeechVoicePresetPolicy.deeperVoiceId(voices, "elevenlabs:custom"),
        )
    }

    @Test
    fun choosesAnAvailableMaleVoiceWhenAnotherTypeIsSelected() {
        assertEquals("phone-male", SpeechVoicePresetPolicy.deeperVoiceId(voices, "phone-female"))
    }

    @Test
    fun fallsBackToSystemDefaultWhenNoMaleVoiceExists() {
        val noMaleVoice = listOf(SpeechVoiceOption("", "System default", false))

        assertEquals("", SpeechVoicePresetPolicy.deeperVoiceId(noMaleVoice, ""))
    }
}

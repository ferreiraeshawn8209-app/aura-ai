package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechVoiceGenderPolicyTest {
    @Test
    fun labelsDesignedAustrianMaleVoicesAsMale() {
        assertEquals("male", SpeechVoiceGenderPolicy.classify("Aura Austrian Deep Male 2"))
        assertEquals("female", SpeechVoiceGenderPolicy.classify("Aura Austrian Female 1"))
    }

    @Test
    fun providerGenderWinsAndUnknownNamesStayUnspecified() {
        assertEquals("female", SpeechVoiceGenderPolicy.classify("Narrator 1", "female"))
        assertEquals("female", SpeechVoiceGenderPolicy.classify("Narrator 2", "feminine"))
        assertEquals("male", SpeechVoiceGenderPolicy.classify("Narrator 3", "masculine"))
        assertEquals("female", SpeechVoiceGenderPolicy.classify("Feminine voice"))
        assertEquals("male", SpeechVoiceGenderPolicy.classify("Masculine voice"))
        assertEquals(null, SpeechVoiceGenderPolicy.classify("Voice 07"))
    }

    @Test
    fun androidEngineGenderFeaturesAreUsedForOpaqueVoiceNames() {
        assertEquals(
            "male",
            SpeechVoiceGenderPolicy.classify("en-us-x-abc-local", featureHints = setOf("gender=male")),
        )
        assertEquals(
            "female",
            SpeechVoiceGenderPolicy.classify("de-at-x-xyz-network", featureHints = setOf("voice_gender:female")),
        )
        assertEquals(
            "Voice type unknown",
            SpeechVoiceGenderPolicy.label("en-us-x-opaque-local", setOf("network", "high_quality")),
        )
    }

    @Test
    fun designedOptionIsSelectableInMaleGroupEvenBeforeVoiceListRefreshes() {
        val voice = SpeechVoiceGenderPolicy.austrianDeepMaleOption("elevenlabs:voice-1", 3)
        assertEquals("male", voice.gender)
        assertEquals("elevenlabs:voice-1", voice.id)
        assertEquals(true, voice.label.startsWith("Male voice · Austrian German · Cinematic deep"))
    }

    @Test
    fun allAustrianStyleProfilesAreDistinctAndClassifiedAsMale() {
        val styles = AustrianVoiceDesignStyle.values()
        assertEquals(3, styles.size)
        assertEquals(3, styles.map { it.description }.distinct().size)
        styles.forEach { style ->
            assertEquals("male", SpeechVoiceGenderPolicy.classify(style.voiceName))
            assertEquals(true, style.description.contains("Austrian German accent"))
        }
    }
}

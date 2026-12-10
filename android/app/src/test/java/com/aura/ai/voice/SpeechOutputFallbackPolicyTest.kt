package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SpeechOutputFallbackPolicyTest {
    @Test
    fun explainsSelectedVoiceFailureWithoutSwitchingToAnotherVoice() {
        assertEquals(
            "ElevenLabs took too long to speak. No alternate voice was used. Check the selected voice's connection and try again.",
            SpeechOutputFallbackPolicy.selectedVoiceFailure("ElevenLabs took too long to speak."),
        )
    }

    @Test
    fun notesThatThePhoneVoiceReadTheReply() {
        assertEquals(
            "The selected voice could not speak, so the phone's voice read the reply.",
            SpeechOutputFallbackPolicy.phoneVoiceFallback(),
        )
    }

    @Test
    fun keepsProviderDetailOutOfTheBothVoicesFailureText() {
        val text = SpeechOutputFallbackPolicy.bothVoicesFailed()
        assertEquals("Aura couldn't speak this reply. Check Voice output in Aura Settings.", text)
        assertFalse(text.contains("ElevenLabs"))
    }

    @Test
    fun explainsMissingFailureReasonWithoutChangingVoices() {
        assertEquals(
            "The selected Austrian voice is unavailable. No alternate voice was used. Check the selected voice's connection and try again.",
            SpeechOutputFallbackPolicy.selectedVoiceFailure(null),
        )
        assertEquals(
            "The selected Austrian voice is unavailable. No alternate voice was used. Check the selected voice's connection and try again.",
            SpeechOutputFallbackPolicy.selectedVoiceFailure("   "),
        )
    }
}

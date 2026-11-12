package com.aura.ai.voice

import org.junit.Assert.assertEquals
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

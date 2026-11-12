package com.aura.ai.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandCaptureFeedbackPolicyTest {
    @Test
    fun handsFreeCaptureFailureAlwaysGetsAnAudibleRecoveryPrompt() {
        assertTrue(
            VoiceCommandCaptureFeedbackPolicy.shouldSpeak(
                wakeWordEnabled = true,
                voiceRepliesEnabled = false,
            ),
        )
    }

    @Test
    fun regularVoiceCaptureSpeaksOnlyWhenVoiceRepliesAreEnabled() {
        assertTrue(
            VoiceCommandCaptureFeedbackPolicy.shouldSpeak(
                wakeWordEnabled = false,
                voiceRepliesEnabled = true,
            ),
        )
        assertFalse(
            VoiceCommandCaptureFeedbackPolicy.shouldSpeak(
                wakeWordEnabled = false,
                voiceRepliesEnabled = false,
            ),
        )
    }
}

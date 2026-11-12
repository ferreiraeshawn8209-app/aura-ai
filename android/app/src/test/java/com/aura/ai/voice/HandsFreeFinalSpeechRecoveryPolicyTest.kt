package com.aura.ai.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandsFreeFinalSpeechRecoveryPolicyTest {
    @Test
    fun retriesWhenFinalAnswerSpeechDidNotCompleteEvenIfAcknowledgementFailed() {
        // A failed acknowledgement or incomplete final segment must not suppress
        // the one retry that attempts to speak the actual answer.
        assertTrue(
            HandsFreeFinalSpeechRecoveryPolicy.shouldReplay(
                voiceRepliesEnabled = true,
                finalReply = "10",
                finalReplyFullyPlayed = false,
                wasInterrupted = false,
            ),
        )
    }

    @Test
    fun doesNotReplayWhenAnswerFullyPlayedOrWasInterrupted() {
        assertFalse(
            HandsFreeFinalSpeechRecoveryPolicy.shouldReplay(
                voiceRepliesEnabled = true,
                finalReply = "10",
                finalReplyFullyPlayed = true,
                wasInterrupted = false,
            ),
        )
        assertFalse(
            HandsFreeFinalSpeechRecoveryPolicy.shouldReplay(
                voiceRepliesEnabled = true,
                finalReply = "10",
                finalReplyFullyPlayed = false,
                wasInterrupted = true,
            ),
        )
        assertFalse(
            HandsFreeFinalSpeechRecoveryPolicy.shouldReplay(
                voiceRepliesEnabled = false,
                finalReply = "10",
                finalReplyFullyPlayed = false,
                wasInterrupted = false,
            ),
        )
        assertFalse(
            HandsFreeFinalSpeechRecoveryPolicy.shouldReplay(
                voiceRepliesEnabled = true,
                finalReply = " ",
                finalReplyFullyPlayed = false,
                wasInterrupted = false,
            ),
        )
    }
}

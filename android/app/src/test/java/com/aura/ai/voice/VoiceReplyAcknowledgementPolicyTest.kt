package com.aura.ai.voice

import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceReplyAcknowledgementPolicyTest {
    @Test
    fun keepsTheMicrophoneClosedForAcknowledgementAndAllowsBargeInDuringTheAnswer() {
        assertFalse(VoiceReplyAcknowledgementPolicy.shouldListenDuringPlayback(isFinalReply = false))
        assertTrue(VoiceReplyAcknowledgementPolicy.shouldListenDuringPlayback(isFinalReply = true))
    }

    @Test
    fun usesExactlyTheRequestedPreActionLine() {
        assertEquals("I'll be back", VoiceReplyAcknowledgementPolicy.MESSAGE)
    }
}

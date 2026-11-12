package com.aura.ai.agent.tool

import com.aura.ai.voice.state.VoiceState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandsFreeAvailabilityPolicyTest {
    @Test
    fun `only a usable listener state is reported as ready`() {
        assertTrue(HandsFreeAvailabilityPolicy.isReady(VoiceState.STANDBY))
        assertTrue(HandsFreeAvailabilityPolicy.isReady(VoiceState.LISTENING))
        assertTrue(HandsFreeAvailabilityPolicy.isReady(VoiceState.PROCESSING))
        assertFalse(HandsFreeAvailabilityPolicy.isReady(VoiceState.INACTIVE))
        assertFalse(HandsFreeAvailabilityPolicy.isReady(VoiceState.STARTING))
        assertFalse(HandsFreeAvailabilityPolicy.isReady(VoiceState.ERROR))
    }

    @Test
    fun `startup failure is distinct from a slow start`() {
        assertTrue(HandsFreeAvailabilityPolicy.isStartupFailure(VoiceState.ERROR))
        assertFalse(HandsFreeAvailabilityPolicy.isStartupFailure(VoiceState.STARTING))
    }

    @Test
    fun `stopping hands-free preserves an active spoken turn`() {
        assertTrue(HandsFreeAvailabilityPolicy.shouldDeferStopUntilReplyEnds(VoiceState.PROCESSING))
        assertTrue(HandsFreeAvailabilityPolicy.shouldDeferStopUntilReplyEnds(VoiceState.SPEAKING))
        assertFalse(HandsFreeAvailabilityPolicy.shouldDeferStopUntilReplyEnds(VoiceState.STANDBY))
        assertFalse(HandsFreeAvailabilityPolicy.shouldDeferStopUntilReplyEnds(VoiceState.LISTENING))
    }
}

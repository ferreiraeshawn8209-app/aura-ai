package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HandsFreeSpeechOutputPolicyTest {
    @Test
    fun reportsAReadableFailureWithoutDiscardingTheReply() {
        assertEquals(
            "Aura couldn't speak the reply. Android's speech engine failed.",
            HandsFreeSpeechOutputPolicy.failureMessage(" Android's speech engine failed. "),
        )
    }

    @Test
    fun doesNotCreateAnErrorForNullOrBlankDetails() {
        assertNull(HandsFreeSpeechOutputPolicy.failureMessage(null))
        assertNull(HandsFreeSpeechOutputPolicy.failureMessage("  "))
    }

    @Test
    fun doesNotTreatPhoneVoiceFallbackOrUserInterruptionAsPlaybackFailure() {
        assertNull(
            HandsFreeSpeechOutputPolicy.failureMessage(
                "ElevenLabs is unavailable. Using your phone's installed voice for this reply.",
                playbackCompleted = true,
            ),
        )
        assertNull(
            HandsFreeSpeechOutputPolicy.failureMessage(
                "Android's speech engine stopped this segment.",
                wasInterrupted = true,
            ),
        )
    }
}

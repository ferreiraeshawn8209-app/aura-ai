package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandsFreeUnexpectedCancellationPolicyTest {
    @Test
    fun recoversOnlyWhenTheUserDidNotStopOrInterruptTheTurn() {
        assertTrue(
            HandsFreeUnexpectedCancellationPolicy.shouldRecover(
                serviceDestroyed = false,
                stopRequestedAfterCurrentTurn = false,
                userInterrupted = false,
            ),
        )
        assertFalse(
            HandsFreeUnexpectedCancellationPolicy.shouldRecover(
                serviceDestroyed = true,
                stopRequestedAfterCurrentTurn = false,
                userInterrupted = false,
            ),
        )
        assertFalse(
            HandsFreeUnexpectedCancellationPolicy.shouldRecover(
                serviceDestroyed = false,
                stopRequestedAfterCurrentTurn = true,
                userInterrupted = false,
            ),
        )
        assertFalse(
            HandsFreeUnexpectedCancellationPolicy.shouldRecover(
                serviceDestroyed = false,
                stopRequestedAfterCurrentTurn = false,
                userInterrupted = true,
            ),
        )
    }

    @Test
    fun providesSpokenRecoveryWhenNoAnswerArrived() {
        assertEquals(
            "Aura's response was cut off before it finished. Please ask again.",
            HandsFreeUnexpectedCancellationPolicy.reply("", finalAnswerReceived = false),
        )
    }

    @Test
    fun marksPartialAnswerAsIncomplete() {
        assertEquals(
            "I found the first issue.\n\n${HandsFreeReplyFailurePolicy.INCOMPLETE_NOTICE}",
            HandsFreeUnexpectedCancellationPolicy.reply(" I found the first issue. ", finalAnswerReceived = false),
        )
    }

    @Test
    fun preservesACompleteAnswerWhenCancellationHappensAfterAnswerEvent() {
        assertEquals(
            "The result is 10.",
            HandsFreeUnexpectedCancellationPolicy.reply(" The result is 10. ", finalAnswerReceived = true),
        )
    }
}

package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HandsFreeInterruptedReplyPolicyTest {
    @Test
    fun preservesNonblankPartialReplyForConfirmedBargeIn() {
        assertEquals(
            "I found the first issue.",
            HandsFreeInterruptedReplyPolicy.replyToPersist(
                partialAnswer = "  I found the first issue.  ",
                hasPendingBargeIn = true,
                assistantMessagePersisted = false,
            ),
        )
    }

    @Test
    fun ignoresCancellationWithoutAConfirmedBargeIn() {
        assertNull(
            HandsFreeInterruptedReplyPolicy.replyToPersist(
                partialAnswer = "Some partial response",
                hasPendingBargeIn = false,
                assistantMessagePersisted = false,
            ),
        )
    }

    @Test
    fun doesNotDuplicateAnAssistantReplyThatWasAlreadySaved() {
        assertNull(
            HandsFreeInterruptedReplyPolicy.replyToPersist(
                partialAnswer = "Some partial response",
                hasPendingBargeIn = true,
                assistantMessagePersisted = true,
            ),
        )
    }

    @Test
    fun doesNotSaveAnEmptyPartialReply() {
        assertNull(
            HandsFreeInterruptedReplyPolicy.replyToPersist(
                partialAnswer = " \n ",
                hasPendingBargeIn = true,
                assistantMessagePersisted = false,
            ),
        )
    }
}

package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class HandsFreeReplyFailurePolicyTest {
    @Test
    fun leavesACompletedReplyAlone() {
        assertEquals("The time is 8:15.", HandsFreeReplyFailurePolicy.reply(" The time is 8:15. ", null))
    }

    @Test
    fun marksAStreamedPartialReplyAsIncomplete() {
        assertEquals(
            "I found two options.\n\n${HandsFreeReplyFailurePolicy.INCOMPLETE_NOTICE}",
            HandsFreeReplyFailurePolicy.reply("I found two options.", "Provider timed out"),
        )
    }

    @Test
    fun usesTheFailureMessageWhenNoReplyWasStreamed() {
        assertEquals("The model timed out.", HandsFreeReplyFailurePolicy.reply("  ", "The model timed out."))
    }
}

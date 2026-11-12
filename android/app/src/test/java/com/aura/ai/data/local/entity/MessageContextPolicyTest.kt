package com.aura.ai.data.local.entity

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MessageContextPolicyTest {
    @Test
    fun failedAssistantMessagesStayVisibleButAreExcludedFromModelContext() {
        val trace = MessageContextPolicy.assistantTrace(failed = true)

        assertEquals("{\"error\":true}", trace)
        assertTrue(MessageContextPolicy.isFailedAssistant(MessageRole.ASSISTANT, trace))
        assertFalse(MessageContextPolicy.includeInConversationContext(MessageRole.ASSISTANT, trace))
    }

    @Test
    fun userAndSuccessfulAssistantMessagesRemainInModelContext() {
        assertTrue(MessageContextPolicy.includeInConversationContext(MessageRole.USER, null))
        assertTrue(MessageContextPolicy.includeInConversationContext(MessageRole.ASSISTANT, null))
        assertFalse(MessageContextPolicy.includeInConversationContext(MessageRole.TOOL, null))
        assertNull(MessageContextPolicy.assistantTrace(failed = false))
    }

    @Test
    fun interruptedAssistantReplyRemainsVisibleAndAvailableForConversationContext() {
        val trace = MessageContextPolicy.interruptedAssistantTrace()

        assertEquals(MessageContextPolicy.INTERRUPTED_TRACE_JSON, trace)
        assertTrue(MessageContextPolicy.isInterruptedAssistant(MessageRole.ASSISTANT, trace))
        assertFalse(MessageContextPolicy.isFailedAssistant(MessageRole.ASSISTANT, trace))
        assertTrue(MessageContextPolicy.includeInConversationContext(MessageRole.ASSISTANT, trace))
        assertFalse(MessageContextPolicy.isInterruptedAssistant(MessageRole.USER, trace))
    }
}

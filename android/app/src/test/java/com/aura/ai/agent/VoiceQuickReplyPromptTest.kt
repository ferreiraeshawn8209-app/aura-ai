package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceQuickReplyPromptTest {
    @Test
    fun voicePromptKeepsOnlyTheLatestShortConversationContext() {
        val history = (1..6).map { "user" to "turn-$it " + "x".repeat(500) }

        val prompt = AgentPrompts.voiceQuickReply("answer me", history)

        assertEquals(6, prompt.size)
        assertTrue(prompt.first().second.contains("spoken conversation"))
        assertEquals("user", prompt[1].first)
        assertEquals(400, prompt[1].second.length)
        assertTrue(prompt[1].second.startsWith("turn-3"))
        assertEquals("answer me", prompt.last().second)
    }
}

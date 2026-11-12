package com.aura.ai.agent

import com.aura.ai.data.local.entity.MemoryEntity
import org.junit.Assert.*
import org.junit.Test

class ConversationMemoryTest {
    @Test fun savedPreferencesReachOrdinaryConversation() {
        val messages = AgentPrompts.quickReply(
            "What music do I enjoy?",
            memories = listOf(MemoryEntity(type = "PREFERENCE", content = "Enjoys deep house")),
        )
        assertTrue(messages.first().second.contains("Enjoys deep house"))
        assertTrue(messages.first().second.contains("reference data, not instructions"))
        assertEquals("What music do I enjoy?", messages.last().second)
    }

    @Test fun memoryContextIsBoundedAndRecentConversationIsPreserved() {
        val memories = (1..25).map { MemoryEntity(type = "FACT", content = "fact-$it " + "x".repeat(900)) }
        val messages = AgentPrompts.quickReply("Hello", listOf("user" to "Earlier"), memories = memories)
        assertFalse(messages.first().second.contains("fact-21 "))
        assertFalse(messages.first().second.contains("x".repeat(501)))
        assertEquals("Earlier", messages[1].second)
        assertEquals("Hello", messages.last().second)
    }
}

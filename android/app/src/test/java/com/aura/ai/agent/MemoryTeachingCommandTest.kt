package com.aura.ai.agent

import org.junit.Assert.*
import org.junit.Test

class MemoryTeachingCommandTest {
    @Test fun explicitTeachingKeepsTheUsersFact() {
        assertEquals("I prefer deep house", MemoryTeachingCommand.extract("Please remember that I prefer deep house"))
        assertEquals("My name is Shawn", MemoryTeachingCommand.extract("memorise My name is Shawn"))
    }
    @Test fun QuestionsAndFutureActionsAreNotStoredAsFacts() {
        assertNull(MemoryTeachingCommand.extract("Remember what I told you?"))
        assertNull(MemoryTeachingCommand.extract("remember to call Joel"))
        assertNull(MemoryTeachingCommand.extract("remember how to code"))
        assertNull(MemoryTeachingCommand.extract("Do you remember me"))
    }
    @Test fun emptyAndOversizedFactsAreNotAccepted() {
        assertNull(MemoryTeachingCommand.extract("remember that"))
        assertNull(MemoryTeachingCommand.extract("remember " + "x".repeat(2001)))
    }

    @Test fun credentialsAreRejectedBeforeTheyCanBecomeMemory() {
        val apiKeyRequest = "remember that my OpenRouter API key is sk-or-v1-1234567890abcdef"
        val tokenRequest = "please remember that my access token is abc123"

        assertNull(MemoryTeachingCommand.extract(apiKeyRequest))
        assertNull(MemoryTeachingCommand.extract(tokenRequest))
        assertTrue(MemoryTeachingCommand.isSensitiveTeachingRequest(apiKeyRequest))
        assertTrue(MemoryTeachingCommand.isSensitiveTeachingRequest(tokenRequest))
    }

    @Test fun sensitiveMemoryDetectionDoesNotMatchOrdinaryTeachingOrQuestions() {
        assertFalse(MemoryTeachingCommand.isSensitiveTeachingRequest("remember that I prefer deep house"))
        assertFalse(MemoryTeachingCommand.isSensitiveTeachingRequest("do you remember my API key?"))
    }

    @Test fun credentialTeachingRequestsAreRedactedBeforeHistoryPersistence() {
        val request = "remember that my API key is sk-or-v1-1234567890abcdef"

        val historyText = MemoryTeachingCommand.redactForHistory(request)

        assertEquals(MemoryTeachingCommand.REDACTED_HISTORY_TEXT, historyText)
        assertFalse(historyText.contains("sk-or-v1-1234567890abcdef"))
        assertEquals(
            "remember that I prefer deep house",
            MemoryTeachingCommand.redactForHistory("remember that I prefer deep house"),
        )
    }
}

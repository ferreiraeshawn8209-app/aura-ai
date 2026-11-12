package com.aura.ai.data.remote

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudChatStreamParserTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun extractsIncrementalAssistantText() {
        val text = CloudChatStreamParser.textFromData(
            """{"choices":[{"index":0,"delta":{"role":"assistant","content":"Hello"}}]}""",
            json,
        )

        assertEquals("Hello", text)
    }

    @Test
    fun ignoresRoleOnlyAndEmptyEvents() {
        assertNull(CloudChatStreamParser.textFromData("""{"choices":[{"delta":{"role":"assistant"}}]}""", json))
        assertNull(CloudChatStreamParser.textFromData("""{"choices":[]}""", json))
        assertNull(CloudChatStreamParser.textFromData("", json))
    }

    @Test
    fun recognizesDoneFrameAndAcceptsCompleteMessageFallback() {
        assertTrue(CloudChatStreamParser.isDone("[DONE]"))
        assertFalse(CloudChatStreamParser.isDone("{\"choices\":[]}"))
        assertEquals(
            "Fallback",
            CloudChatStreamParser.textFromData("""{"choices":[{"message":{"content":"Fallback"}}]}""", json),
        )
    }
}

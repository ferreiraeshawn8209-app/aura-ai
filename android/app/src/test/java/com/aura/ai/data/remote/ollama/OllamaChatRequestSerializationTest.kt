package com.aura.ai.data.remote.ollama

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OllamaChatRequestSerializationTest {
    @Test
    fun serializesKeepAliveWithTheOllamaApiFieldName() {
        val payload = Json.encodeToString(
            OllamaChatRequest.serializer(),
            OllamaChatRequest(
                model = "qwen3:1.7b",
                messages = listOf(OllamaChatMessage(role = "user", content = "Hi")),
                keepAlive = "0",
            ),
        )

        assertTrue(payload.contains("\"keep_alive\":\"0\""))
        assertFalse(payload.contains("keepAlive"))
    }
}

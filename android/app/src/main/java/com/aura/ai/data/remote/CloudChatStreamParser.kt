package com.aura.ai.data.remote

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/** Extracts text from the data frames used by OpenAI-compatible streamed chat APIs. */
internal object CloudChatStreamParser {
    fun isDone(data: String): Boolean = data.trim() == "[DONE]"

    fun textFromData(data: String, json: Json): String? {
        if (data.isBlank() || isDone(data)) return null
        val event = json.decodeFromString<CloudChatStreamEvent>(data)
        return event.choices.firstNotNullOfOrNull { choice ->
            choice.delta?.content?.takeIf(String::isNotBlank)
                ?: choice.message?.content?.takeIf(String::isNotBlank)
        }
    }
}

@Serializable
private data class CloudChatStreamEvent(val choices: List<CloudChatStreamChoice> = emptyList())

@Serializable
private data class CloudChatStreamChoice(
    val delta: CloudChatStreamDelta? = null,
    val message: CloudChatStreamMessage? = null,
)

@Serializable
private data class CloudChatStreamDelta(val content: String? = null)

@Serializable
private data class CloudChatStreamMessage(val content: String? = null)

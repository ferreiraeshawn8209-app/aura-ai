package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechTextFormatterTest {
    @Test
    fun keepsPlainConversationalTextNatural() {
        assertEquals("Hey, I'm here. What do you need?", SpeechTextFormatter.clean("Hey, I'm here. What do you need?"))
    }

    @Test
    fun removesMarkdownAndDoesNotReadRawLinks() {
        assertEquals(
            "Done. Open the app. I've put the link in the chat.",
            SpeechTextFormatter.clean("**Done.** [Open the app](https://example.com/aura)."),
        )
    }

    @Test
    fun codeBlocksAreReferredToInChatInsteadOfReadAloud() {
        assertEquals(
            "I've put the code in the chat.",
            SpeechTextFormatter.clean("```kotlin\nval answer = 42\n```"),
        )
    }

    @Test
    fun turnsListMarkersIntoOrdinarySpeech() {
        assertEquals("First step Second step", SpeechTextFormatter.clean("- First step\n2. Second step"))
    }
}

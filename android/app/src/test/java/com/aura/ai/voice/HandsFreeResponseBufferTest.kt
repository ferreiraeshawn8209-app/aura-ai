package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class HandsFreeResponseBufferTest {
    @Test
    fun discardingFailedProviderOutputResetsBothSavedAndSpokenText() {
        val response = HandsFreeResponseBuffer()
        response.append("partial local answer")

        response.reset()
        response.append("cloud answer")

        assertEquals("cloud answer", response.answer.toString())
        assertEquals("cloud answer", response.speech.toString())
    }
}

package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceSpeechSegmenterTest {
    @Test
    fun releasesCompletedSentenceWithoutWaitingForTheWholeAnswer() {
        val buffer = StringBuilder("Sure, I can help with that.")

        assertEquals(listOf("Sure, I can help with that."), VoiceSpeechSegmenter.takeReadySegments(buffer, flush = false))
        assertEquals("", buffer.toString())
    }

    @Test
    fun releasesLongStreamingReplyAtAnEarlyWordBoundary() {
        val buffer = StringBuilder("Here is a useful answer that can begin speaking while the rest of the response is still being generated")

        val segments = VoiceSpeechSegmenter.takeReadySegments(buffer, flush = false)

        assertEquals(true, segments.isNotEmpty())
        assertEquals(true, segments.all { it.length <= 48 })
        assertEquals(true, buffer.isNotEmpty())
    }

    @Test
    fun releasesACompleteClauseAtAnEarlyComma() {
        val buffer = StringBuilder("Here is a quicker spoken reply, and the rest is still arriving")

        assertEquals(listOf("Here is a quicker spoken reply,"), VoiceSpeechSegmenter.takeReadySegments(buffer, flush = false))
        assertEquals(" and the rest is still arriving", buffer.toString())
    }

    @Test
    fun flushesShortFinalAnswer() {
        val buffer = StringBuilder("No problem")

        assertEquals(listOf("No problem"), VoiceSpeechSegmenter.takeReadySegments(buffer, flush = true))
    }
}

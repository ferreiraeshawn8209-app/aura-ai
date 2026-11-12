package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeSpeechPlaybackStateTest {
    @Test
    fun staleCompletionDoesNotClearTheNewUtterance() {
        val state = NativeSpeechPlaybackState()
        state.begin("first", "First reply")
        state.begin("second", "Follow-up reply")

        assertFalse(state.finish("first"))
        assertTrue(state.isCurrent("second"))
        assertEquals("Follow-up reply", state.currentText())
        assertTrue(state.finish("second"))
        assertEquals("", state.currentText())
    }

    @Test
    fun completionAfterStopIsIgnored() {
        val state = NativeSpeechPlaybackState()
        state.begin("interrupted", "Old answer")
        state.stop()

        assertFalse(state.isCurrent("interrupted"))
        assertFalse(state.finish("interrupted"))
        assertEquals("", state.currentText())
    }
}

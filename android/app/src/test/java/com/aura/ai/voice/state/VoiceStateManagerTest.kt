package com.aura.ai.voice.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceStateManagerTest {
    @Test
    fun tracksTheActiveVoiceLifecycle() {
        val manager = VoiceStateManager()

        assertEquals(VoiceState.INACTIVE, manager.getCurrentState())
        manager.transitionTo(VoiceState.STARTING)
        assertEquals(VoiceState.STARTING, manager.currentState.value)
        manager.transitionTo(VoiceState.STANDBY)
        manager.transitionTo(VoiceState.WAKE_WORD_DETECTED)
        assertEquals(VoiceState.WAKE_WORD_DETECTED, manager.getCurrentState())
        manager.transitionTo(VoiceState.LISTENING)
        assertEquals(VoiceState.LISTENING, manager.currentState.value)
        manager.transitionTo(VoiceState.PROCESSING)
        assertTrue(manager.isProcessing())
        manager.transitionTo(VoiceState.SPEAKING)
        assertTrue(manager.isProcessing())
        manager.transitionTo(VoiceState.INTERRUPTED)
        assertTrue(manager.isProcessing())
        manager.transitionTo(VoiceState.LISTENING)
        assertFalse(manager.isProcessing())
    }

    @Test
    fun standbyAndRecoverableErrorAreNotReportedAsProcessing() {
        val manager = VoiceStateManager()

        assertFalse(manager.isProcessing())
        manager.transitionTo(VoiceState.ERROR)
        assertFalse(manager.isProcessing())
    }

    @Test
    fun transcriptPreviewIsTrimmedAndCanBeCleared() {
        val manager = VoiceStateManager()

        manager.showTranscriptPreview("  yo yo yo, what time is it?  ")
        assertEquals("yo yo yo, what time is it?", manager.transcriptPreview.value)

        manager.showTranscriptPreview("x".repeat(200))
        assertEquals(160, manager.transcriptPreview.value.length)

        manager.clearTranscriptPreview()
        assertEquals("", manager.transcriptPreview.value)
    }

    @Test
    fun voiceErrorDetailIsTrimmedBoundedAndClearable() {
        val manager = VoiceStateManager()

        manager.showError("  Offline speech model could not load.  ")
        assertEquals("Offline speech model could not load.", manager.errorMessage.value)

        manager.showError("x".repeat(250))
        assertEquals(200, manager.errorMessage.value?.length)

        manager.clearError()
        assertEquals(null, manager.errorMessage.value)
    }
}

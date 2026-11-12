package com.aura.ai.voice

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VoiceCommandCapturePolicyTest {
    @Test
    fun usesTheSystemRecognizerForTheNextTurnOnceConversationIsActive() {
        assertTrue(VoiceCommandCapturePolicy.shouldUsePlatformRecognizerForNextTurn(conversationActive = true))
        assertFalse(VoiceCommandCapturePolicy.shouldUsePlatformRecognizerForNextTurn(conversationActive = false))
    }
}

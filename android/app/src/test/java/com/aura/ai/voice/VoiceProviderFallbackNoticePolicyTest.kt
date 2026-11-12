package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceProviderFallbackNoticePolicyTest {
    @Test
    fun exposesHostedFallbackNoticeInNotification() {
        val detail = "Local Ollama timed out. Trying OpenRouter. The request will be sent to a hosted provider and may incur charges."

        assertEquals(detail, VoiceProviderFallbackNoticePolicy.notificationText(detail))
    }

    @Test
    fun doesNotExposeLocalFallbackAsAHostedCostNotice() {
        assertNull(VoiceProviderFallbackNoticePolicy.notificationText("Trying another local model."))
    }
}

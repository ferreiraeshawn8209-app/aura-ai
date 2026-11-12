package com.aura.ai.agent.tool

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WhatsAppLinkPolicyTest {
    @Test
    fun normalizesInternationalPhoneNumberToDigits() {
        assertEquals("27821234567", WhatsAppLinkPolicy.normalizeInternationalNumber("+27 (82) 123-4567"))
    }

    @Test
    fun rejectsInvalidNumbersAndEmptyOrOversizedMessages() {
        assertNull(WhatsAppLinkPolicy.normalizeInternationalNumber("123"))
        assertNull(WhatsAppLinkPolicy.normalizeInternationalNumber("+27 82 CALL ME"))
        assertNull(WhatsAppLinkPolicy.composeUrl("+27 82 123 4567", "  "))
        assertNull(WhatsAppLinkPolicy.composeUrl("+27 82 123 4567", "x".repeat(10_001)))
    }

    @Test
    fun encodesMessageIntoOfficialWhatsAppClickToChatLink() {
        assertEquals(
            "https://wa.me/27821234567?text=Hello%20there%21%20%26%20thanks",
            WhatsAppLinkPolicy.composeUrl("+27 82 123 4567", "Hello there! & thanks"),
        )
    }
}

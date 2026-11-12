package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordLanguageFallbackTest {
    @Test
    fun triesExactLocaleBaseLanguageAndProviderDefault() {
        val fallback = WakeWordLanguageFallback("en-ZA")

        assertEquals("en-ZA", fallback.current())
        assertTrue(fallback.advance())
        assertEquals("en", fallback.current())
        assertTrue(fallback.advance())
        assertNull(fallback.current())
        assertFalse(fallback.advance())
    }

    @Test
    fun languageWithoutRegionFallsBackDirectlyToProviderDefault() {
        val fallback = WakeWordLanguageFallback("af")

        assertEquals("af", fallback.current())
        assertTrue(fallback.advance())
        assertNull(fallback.current())
        assertFalse(fallback.advance())
    }

    @Test
    fun startsTheNextTurnWithTheWorkingEnglishFallbackInsteadOfRetryingUnsupportedRegion() {
        val fallback = WakeWordLanguageFallback(
            deviceLanguageTag = "en-ZA",
            preferredLanguageTag = "en",
            hasPreferredLanguage = true,
        )

        assertEquals("en", fallback.current())
        assertTrue(fallback.advance())
        assertNull(fallback.current())
        assertFalse(fallback.advance())
    }

    @Test
    fun startsWithRememberedProviderDefaultWhenThatWasTheWorkingChoice() {
        val fallback = WakeWordLanguageFallback(
            deviceLanguageTag = "en-ZA",
            preferredLanguageTag = null,
            hasPreferredLanguage = true,
        )

        assertNull(fallback.current())
        assertTrue(fallback.advance())
        assertEquals("en-ZA", fallback.current())
    }
}

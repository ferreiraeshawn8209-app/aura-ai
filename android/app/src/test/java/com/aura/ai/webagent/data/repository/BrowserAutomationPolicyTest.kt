package com.aura.ai.webagent.data.repository

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrowserAutomationPolicyTest {
    @Test
    fun `accepts standard-port credential-free https addresses`() {
        assertEquals("https://example.com/path", BrowserAutomationPolicy.httpsUrl(" https://example.com/path ").toString())
    }

    @Test
    fun `rejects insecure nonstandard and credentialed urls`() {
        listOf(
            "http://example.com/",
            "javascript:alert(1)",
            "https://user:pass@example.com/",
            "https://example.com:8443/",
        ).forEach { assertNull(BrowserAutomationPolicy.httpsUrl(it), it) }
    }

    @Test
    fun `accepts bounded selectors and redacts query and fragment from reported url`() {
        assertTrue(BrowserAutomationPolicy.selector("#message").orEmpty().isNotBlank())
        assertNull(BrowserAutomationPolicy.selector(" "))
        assertFalse(BrowserAutomationPolicy.selector("x".repeat(301)) != null)
        assertEquals("Send message", BrowserAutomationPolicy.linkLabel("  Send\n  message "))
        assertNull(BrowserAutomationPolicy.linkLabel(" "))
        assertEquals("https://example.com/path", BrowserAutomationPolicy.displayUrl("https://example.com/path?token=secret#private"))
    }
}

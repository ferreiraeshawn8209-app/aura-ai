package com.aura.ai.research

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class WebsiteSeoGoalPolicyTest {
    @Test
    fun createsAndReadsAWebsiteGoal() {
        val topic = WebsiteSeoGoalPolicy.createTopic(
            "https://Example.com/services/",
            "Wedding DJ   Cape Town",
        )

        assertNotNull(topic)
        val goal = WebsiteSeoGoalPolicy.parseTopic(topic!!)
        assertEquals("example.com", goal?.host)
        assertEquals("https://example.com", goal?.origin)
        assertEquals("Wedding DJ Cape Town", goal?.searchPhrase)
        assertEquals("Daily SEO: example.com · Wedding DJ Cape Town", WebsiteSeoGoalPolicy.displayTitle(topic))
    }

    @Test
    fun rejectsInsecurePrivateAndCredentialedWebsiteAddresses() {
        listOf(
            "http://example.com",
            "https://localhost",
            "https://aura.local",
            "https://192.168.1.10",
            "https://user:pass@example.com",
            "https://example.com:8443",
            "https://example.com/?token=secret",
        ).forEach { url ->
            assertNull(url, WebsiteSeoGoalPolicy.createTopic(url, "wedding DJ Cape Town"))
        }
    }

    @Test
    fun rejectsBlankAndOverlongSearchPhrases() {
        assertNull(WebsiteSeoGoalPolicy.createTopic("https://example.com", " "))
        assertNull(WebsiteSeoGoalPolicy.createTopic("https://example.com", "x".repeat(101)))
    }

    @Test
    fun leavesRegularResearchTopicsUntouched() {
        assertEquals("Android speech recognition", WebsiteSeoGoalPolicy.displayTitle("Android speech recognition"))
        assertNull(WebsiteSeoGoalPolicy.parseTopic("Android speech recognition"))
    }
}

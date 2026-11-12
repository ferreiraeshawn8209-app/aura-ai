package com.aura.ai.research

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebsiteSeoSitemapPolicyTest {
    private val goal = WebsiteSeoGoalPolicy.parseTopic(
        WebsiteSeoGoalPolicy.createTopic("https://beatkulture.co.za", "DJ hire in Pretoria")!!,
    )!!

    @Test
    fun selectsTheSameSitePageThatBestMatchesTheServiceAndArea() {
        val sitemap = """
            <loc>https://other.example/dj-hire-pretoria</loc>
            <loc>https://beatkulture.co.za/contact</loc>
            <loc>https://www.beatkulture.co.za/dj-hire-pretoria</loc>
            <loc>https://beatkulture.co.za/dj-hire</loc>
        """.trimIndent()

        assertEquals(
            "https://www.beatkulture.co.za/dj-hire-pretoria",
            WebsiteSeoSitemapPolicy.selectRelevantPage(sitemap, goal),
        )
    }

    @Test
    fun ignoresHomepagesAssetsQueryUrlsAndUnrelatedPages() {
        val sitemap = """
            <loc>https://beatkulture.co.za/</loc>
            <loc>https://beatkulture.co.za/assets/dj-hire-pretoria.jpg</loc>
            <loc>https://beatkulture.co.za/dj-hire-pretoria?campaign=1</loc>
            <loc>https://beatkulture.co.za/contact</loc>
        """.trimIndent()

        assertEquals(null, WebsiteSeoSitemapPolicy.selectRelevantPage(sitemap, goal))
    }

    @Test
    fun confirmsRedirectedPageStillBelongsToTheSameSite() {
        assertTrue(WebsiteSeoSitemapPolicy.isSameSite("https://www.beatkulture.co.za/dj-hire", goal.host))
        assertFalse(WebsiteSeoSitemapPolicy.isSameSite("https://another.example/dj-hire", goal.host))
    }
}

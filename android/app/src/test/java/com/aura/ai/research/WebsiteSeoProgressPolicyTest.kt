package com.aura.ai.research

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebsiteSeoProgressPolicyTest {
    @Test
    fun firstReviewIsExplicitlyMarkedAsBaseline() {
        val rendered = WebsiteSeoProgressPolicy.render(
            updates = listOf(WebsiteSeoProgressUpdate("improved", "A change was made", listOf("https://beatkulture.co.za/"))),
            fetchedUrls = setOf("https://beatkulture.co.za/"),
            websiteHost = "beatkulture.co.za",
            hasPreviousReport = false,
        )

        assertTrue(rendered.contains("baseline review"))
        assertFalse(rendered.contains("Improvement observed"))
    }

    @Test
    fun progressOnlyUsesExactCurrentSameSiteCitations() {
        val rendered = WebsiteSeoProgressPolicy.render(
            updates = listOf(
                WebsiteSeoProgressUpdate("improved", "The service page now has a clear booking call to action.", listOf("https://beatkulture.co.za/services")),
                WebsiteSeoProgressUpdate("still_present", "A claim without a fetched page citation.", listOf("https://old.example/services")),
                WebsiteSeoProgressUpdate("newly_observed", "A fabricated URL is not acceptable.", listOf("https://beatkulture.co.za/not-fetched")),
            ),
            fetchedUrls = setOf("https://beatkulture.co.za/services"),
            websiteHost = "beatkulture.co.za",
            hasPreviousReport = true,
        )

        assertTrue(rendered.contains("Improvement observed"))
        assertTrue(rendered.contains("https://beatkulture.co.za/services"))
        assertFalse(rendered.contains("claim without a fetched"))
        assertFalse(rendered.contains("fabricated URL"))
    }

    @Test
    fun previousReportContextIsBoundedAndEmptyReportsAreIgnored() {
        val context = WebsiteSeoProgressPolicy.previousReportContext(
            completedAt = 1_782_000_000_000,
            summary = "Earlier summary",
            findings = "x".repeat(5_000),
        )

        assertTrue(context.orEmpty().length <= 3_000)
        assertTrue(context.orEmpty().contains("Prior review notes:"))
        assertNull(WebsiteSeoProgressPolicy.previousReportContext(null, "", ""))
    }

    @Test
    fun comparisonPromptTreatsPriorReportAsUnverifiedContext() {
        val prompt = WebsiteSeoProgressPolicy.comparisonInstructions("Prior summary")

        assertTrue(prompt.contains("unverified model output"))
        assertTrue(prompt.contains("current same-site source URLs"))
        assertTrue(prompt.contains("Never use an older report's citations"))
    }
}

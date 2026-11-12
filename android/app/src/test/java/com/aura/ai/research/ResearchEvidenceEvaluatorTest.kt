package com.aura.ai.research

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchEvidenceEvaluatorTest {
    @Test
    fun rendersOnlyRecommendationsCitingFetchedSources() {
        val website = "https://company.example/"
        val googleGuide = "https://developers.google.com/search/docs/fundamentals/seo-starter-guide"
        val result = ResearchEvidenceEvaluator.assess(
            findings = emptyList(),
            disagreements = emptyList(),
            recommendations = listOf(
                ResearchRecommendationDraft(
                    action = "Add a clear page title describing the service and city.",
                    rationale = "The current page title is generic and the guide recommends descriptive titles.",
                    priority = "HIGH",
                    sourceUrls = listOf(website, googleGuide),
                ),
                ResearchRecommendationDraft(
                    action = "Buy links from these unrelated sites.",
                    rationale = "This citation was not among the fetched evidence.",
                    priority = "high",
                    sourceUrls = listOf("https://not-fetched.example/"),
                ),
            ),
            fetchedUrls = setOf(website, googleGuide),
        )

        assertTrue(result.text.contains("[high] Add a clear page title"))
        assertTrue(result.text.contains("Sources: $website, $googleGuide"))
        assertFalse(result.text.contains("Buy links"))
    }

    @Test
    fun reportsWhenNoEvidenceLinkedActionsAreAvailable() {
        val result = ResearchEvidenceEvaluator.assess(
            findings = emptyList(),
            disagreements = emptyList(),
            fetchedUrls = emptySet(),
        )

        assertTrue(result.text.contains("No evidence-linked actions were returned"))
    }
}

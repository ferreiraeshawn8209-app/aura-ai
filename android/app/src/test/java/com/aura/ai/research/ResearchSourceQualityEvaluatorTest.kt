package com.aura.ai.research

import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchSourceQualityEvaluatorTest {
    @Test
    fun reportsPublisherAndMetadataSignalsWithoutScoringTrust() {
        val text = ResearchSourceQualityEvaluator.assess(
            listOf(
                ResearchSource(
                    title = "Developer guide",
                    url = "https://developer.android.com/guide",
                    retrievedAt = 1L,
                    author = "Android team",
                    publishedAt = "2026-08-12",
                ),
                ResearchSource(
                    title = "News article",
                    url = "https://news.example.com/story",
                    retrievedAt = 1L,
                ),
            ),
        )

        assertTrue(text.contains("not a trust or accuracy rating"))
        assertTrue(text.contains("configured official-documentation host"))
        assertTrue(text.contains("publisher-declared author present"))
        assertTrue(text.contains("other public web host; publisher authority is unclassified"))
        assertTrue(text.contains("no author or publication-date metadata detected"))
    }

    @Test
    fun identifiesGovernmentDomainCue() {
        val text = ResearchSourceQualityEvaluator.assess(
            listOf(ResearchSource("Guidance", "https://health.gov.za/guidance", 1L)),
        )

        assertTrue(text.contains("government-domain cue"))
    }
}

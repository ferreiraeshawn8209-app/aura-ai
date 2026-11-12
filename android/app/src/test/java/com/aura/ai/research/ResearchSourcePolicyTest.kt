package com.aura.ai.research

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Test

class ResearchSourcePolicyTest {
    @Test
    fun olderSavedSourcesDecodeWithMissingPublisherMetadata() {
        val sources = Json.decodeFromString<List<ResearchSource>>(
            """[{"title":"Android guide","url":"https://developer.example/guide","retrievedAt":1760000000000}]""",
        )

        assertEquals(1, sources.size)
        assertEquals(null, sources.single().author)
        assertEquals(null, sources.single().publishedAt)
    }

    @Test
    fun extractsAtMostTwoHttpsSourcesFromDifferentHostsWithTitles() {
        val result = ResearchSourcePolicy.extractCandidates(
            """Search results:
                |1. First useful source
                |https://example.com/article
                |2. Another page on same host
                |https://example.com/other
                |3. Second domain
                |https://docs.example.org/guide
                |4. Third domain
                |https://news.example.net/story
            """.trimMargin(),
        )

        assertEquals(2, result.size)
        assertEquals("First useful source", result[0].title)
        assertEquals("Second domain", result[1].title)
        assertTrue(result.all { it.url.startsWith("https://") })
    }

    @Test
    fun rejectsSearchLandingPageAndNonHttpsLinks() {
        val result = ResearchSourcePolicy.extractCandidates(
            """https://duckduckgo.com/?q=test
                |https://example.com/good
                |http://insecure.example.org/page
            """.trimMargin(),
        )

        assertEquals(listOf("https://example.com/good"), result.map { it.url })
    }

    @Test
    fun excludesTheWebsiteBeingAuditedFromCompetitorResults() {
        val result = ResearchSourcePolicy.extractCandidates(
            """1. My own site
                |https://example.com/services
                |2. A competitor
                |https://competitor.example.org/services
            """.trimMargin(),
            limit = 2,
            excludedHosts = setOf("example.com"),
        )

        assertEquals(listOf("https://competitor.example.org/services"), result.map { it.url })
    }

    @Test
    fun longevitySourcesMustMatchAnAllowedEvidenceHost() {
        val result = ResearchSourcePolicy.extractCandidates(
            """1. Trial record
                |https://clinicaltrials.gov/study/NCT00000001
                |2. Spoofed PubMed host
                |https://pubmed.ncbi.nlm.nih.gov.attacker.example/article
                |3. NIA public guidance
                |https://www.nia.nih.gov/health/healthy-aging
                |4. Commercial supplement blog
                |https://supplements.example/blog/longevity
            """.trimMargin(),
            allowedHosts = DefaultLongevityResearchGoal.allowedHosts,
        )

        assertEquals(
            listOf(
                "https://clinicaltrials.gov/study/NCT00000001",
                "https://www.nia.nih.gov/health/healthy-aging",
            ),
            result.map { it.url },
        )
    }

    @Test
    fun labelsHealthAgencyAndTrialRegistrySourcesWithTheirConfiguredCue() {
        val cues = ResearchSourceQualityEvaluator.assess(
            listOf(
                ResearchSource("Trial", "https://clinicaltrials.gov/study/NCT00000001", 1L),
                ResearchSource("Health agency", "https://www.who.int/news/item/example", 1L),
            ),
        )

        assertTrue(cues.contains("clinicaltrials.gov: configured research database or trial registry"))
        assertTrue(cues.contains("www.who.int: configured public-health agency"))
        assertTrue(cues.contains("not a trust or accuracy rating"))
    }

    @Test
    fun citationsMustExactlyMatchPagesThatWereFetched() {
        val allowed = setOf("https://one.example/page", "https://two.example/docs")
        assertEquals(
            listOf("https://one.example/page"),
            ResearchSourcePolicy.allowedCitations(
                listOf("https://one.example/page", "https://attacker.example/injected", "https://one.example/page"),
                allowed,
            ),
        )
    }

    @Test
    fun reportsCitationCoverageWithoutClaimingProofAndDropsUnsupportedDisagreements() {
        val result = ResearchEvidenceEvaluator.assess(
            findings = listOf(
                ResearchFindingDraft(
                    claim = "The feature works offline.",
                    sourceUrls = listOf("https://one.example/page", "https://two.example/docs"),
                    confidence = "high",
                ),
                ResearchFindingDraft(
                    claim = "The feature uses local storage.",
                    sourceUrls = listOf("https://one.example/page"),
                    confidence = "invalid",
                ),
                ResearchFindingDraft(
                    claim = "This unsupported claim has no valid evidence.",
                    sourceUrls = listOf("https://outside.example/claim"),
                    confidence = "high",
                ),
            ),
            disagreements = listOf(
                ResearchDisagreementDraft(
                    description = "The pages report different minimum versions.",
                    sourceUrls = listOf("https://one.example/page", "https://two.example/docs"),
                ),
                ResearchDisagreementDraft(
                    description = "This conflict has no second source.",
                    sourceUrls = listOf("https://one.example/page", "https://outside.example/claim"),
                ),
            ),
            fetchedUrls = setOf("https://one.example/page", "https://two.example/docs"),
        )

        assertEquals(1, result.multiHostCitedFindings)
        assertEquals(1, result.singleHostCitedFindings)
        assertTrue(result.text.contains("cites multiple hosts"))
        assertTrue(result.text.contains("cites one host"))
        assertTrue(result.text.contains("exact support and source independence are unverified"))
        assertTrue(result.text.contains("model-reported confidence"))
        assertTrue(result.text.contains("Model-flagged possible disagreement; review both pages"))
        assertTrue(result.text.contains("Host variety does not establish source quality"))
        assertTrue(!result.text.contains("corroborated"))
        assertTrue(!result.text.contains("This conflict has no second source"))
        assertTrue(!result.text.contains("unsupported claim has no valid evidence"))
    }
}

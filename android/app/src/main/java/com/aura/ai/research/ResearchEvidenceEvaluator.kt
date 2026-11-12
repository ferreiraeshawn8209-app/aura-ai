package com.aura.ai.research

import java.net.URI

internal data class ResearchFindingDraft(
    val claim: String,
    val sourceUrls: List<String>,
    val confidence: String,
)

internal data class ResearchDisagreementDraft(
    val description: String,
    val sourceUrls: List<String>,
)

internal data class ResearchRecommendationDraft(
    val action: String,
    val rationale: String,
    val priority: String,
    val sourceUrls: List<String>,
)

internal data class ResearchEvidenceAssessment(
    val text: String,
    val multiHostCitedFindings: Int,
    val singleHostCitedFindings: Int,
)

/** Checks citation provenance; it does not claim that citations independently prove a finding. */
internal object ResearchEvidenceEvaluator {
    fun assess(
        findings: List<ResearchFindingDraft>,
        disagreements: List<ResearchDisagreementDraft>,
        recommendations: List<ResearchRecommendationDraft> = emptyList(),
        fetchedUrls: Set<String>,
    ): ResearchEvidenceAssessment {
        val renderedFindings = mutableListOf<String>()
        var multiHostCited = 0
        var singleHostCited = 0
        findings.take(8).forEach { finding ->
            val claim = finding.claim.trim().take(500)
            val citations = ResearchSourcePolicy.allowedCitations(finding.sourceUrls, fetchedUrls)
            val domainCount = domains(citations).size
            if (claim.length < 8 || citations.isEmpty()) return@forEach
            val level = if (domainCount >= 2) {
                multiHostCited += 1
                "cites multiple hosts; exact support and source independence are unverified"
            } else {
                singleHostCited += 1
                "cites one host; exact support is unverified"
            }
            val confidence = finding.confidence.lowercase().takeIf { it in CONFIDENCE_LEVELS } ?: "low"
            renderedFindings += "• $claim ($level; model-reported confidence: $confidence)\n  Sources: ${citations.joinToString(", ")}"
        }

        val eligibleDisagreements = disagreements.asSequence().mapNotNull { disagreement ->
            val description = disagreement.description.trim().take(400)
            val citations = ResearchSourcePolicy.allowedCitations(disagreement.sourceUrls, fetchedUrls)
            if (description.length < 8 || domains(citations).size < 2) null
            else "• Model-flagged possible disagreement; review both pages: $description\n  Sources: ${citations.joinToString(", ")}"
        }.take(4).toList()

        val eligibleRecommendations = recommendations.asSequence().mapNotNull { recommendation ->
            val action = recommendation.action.trim().take(400)
            val rationale = recommendation.rationale.trim().take(400)
            val citations = ResearchSourcePolicy.allowedCitations(recommendation.sourceUrls, fetchedUrls)
            if (action.length < 8 || rationale.length < 8 || citations.isEmpty()) null
            else {
                val priority = recommendation.priority.lowercase().takeIf { it in PRIORITIES } ?: "medium"
                "• [$priority] $action\n  Why: $rationale\n  Sources: ${citations.joinToString(", ")}"
            }
        }.take(5).toList()

        val domainsFetched = domains(fetchedUrls.toList()).size
        val totalClaims = multiHostCited + singleHostCited
        val coverage = when {
            totalClaims == 0 -> "Citation check: no findings had citations matching the fetched pages."
            else -> "Citation check: $domainsFetched distinct hosts fetched; $multiHostCited of $totalClaims findings cite multiple hosts and $singleHostCited cite one. Host variety does not establish source quality, independence, or that a page supports its claim; review the linked pages."
        }
        val text = buildList {
            add(coverage)
            addAll(renderedFindings)
            addAll(eligibleDisagreements)
            add("Recommended actions for owner review:")
            if (eligibleRecommendations.isEmpty()) {
                add("No evidence-linked actions were returned. Run the audit again or review the linked source pages manually.")
            } else {
                addAll(eligibleRecommendations)
            }
        }.joinToString("\n\n")
        return ResearchEvidenceAssessment(text, multiHostCited, singleHostCited)
    }

    private fun domains(urls: List<String>): Set<String> = urls.mapNotNull { url ->
        runCatching { URI(url).host?.lowercase() }.getOrNull()
    }.toSet()

    private val CONFIDENCE_LEVELS = setOf("high", "medium", "low")
    private val PRIORITIES = setOf("high", "medium", "low")
}

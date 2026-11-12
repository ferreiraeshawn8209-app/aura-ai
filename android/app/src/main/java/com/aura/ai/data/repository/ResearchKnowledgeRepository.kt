package com.aura.ai.data.repository

import com.aura.ai.data.local.dao.ResearchDao
import com.aura.ai.research.ResearchSource
import dagger.Reusable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.time.Instant
import javax.inject.Inject

/** Exposes only explicitly approved, relevant, dated research as bounded prompt context. */
@Reusable
class ResearchKnowledgeRepository @Inject constructor(
    private val dao: ResearchDao,
    private val json: Json,
) {
    suspend fun contextFor(request: String): List<String> {
        val requestTerms = terms(request)
        if (requestTerms.isEmpty()) return emptyList()
        return dao.recentApprovedReports(MAX_CANDIDATES)
            .mapNotNull { report ->
                val topicTerms = terms(report.topic)
                val overlap = requestTerms.count { it in topicTerms }
                if (overlap == 0) null else report to overlap
            }
            .sortedWith(compareByDescending<Pair<com.aura.ai.data.local.entity.ResearchReportEntity, Int>> { it.second }
                .thenByDescending { it.first.completedAt ?: it.first.createdAt })
            .take(MAX_NOTES)
            .map { (report, _) ->
                val sources = runCatching { json.decodeFromString<List<ResearchSource>>(report.sourcesJson) }
                    .getOrDefault(emptyList())
                    .take(2)
                buildString {
                    append("Topic: ${report.topic.take(160)}. ")
                    append("Completed: ${Instant.ofEpochMilli(report.completedAt ?: report.createdAt)}. ")
                    append("Summary: ${report.summary.take(MAX_SUMMARY)} ")
                    if (report.findings.isNotBlank()) append("Findings: ${report.findings.take(MAX_FINDINGS)} ")
                    if (sources.isNotEmpty()) append("Sources: ${sources.joinToString("; ") { "${it.title.take(100)} — ${it.url}" }}")
                }.take(MAX_CONTEXT_CHARS)
            }
    }

    private fun terms(value: String): Set<String> = Regex("[\\p{L}\\p{N}]{3,}")
        .findAll(value.lowercase())
        .map { it.value }
        .filterNot { it in STOP_WORDS }
        .toSet()

    companion object {
        const val MAX_CANDIDATES = 20
        const val MAX_NOTES = 2
        const val MAX_SUMMARY = 900
        const val MAX_FINDINGS = 1_200
        const val MAX_CONTEXT_CHARS = 2_500
        val STOP_WORDS = setOf("the", "and", "for", "with", "from", "about", "what", "when", "where", "does", "did", "can", "could", "would", "should", "tell", "explain", "please", "about")
    }
}

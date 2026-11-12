package com.aura.ai.research

import java.net.URI
import java.util.Locale

/** Reports deterministic publisher/domain and metadata cues without assigning a trust score. */
internal object ResearchSourceQualityEvaluator {
    private val officialDocumentationHosts = setOf(
        "developer.android.com",
        "docs.github.com",
        "learn.microsoft.com",
        "docs.oracle.com",
        "docs.python.org",
        "developer.mozilla.org",
        "developer.apple.com",
        "kotlinlang.org",
        "ai.google.dev",
        "platform.openai.com",
    )
    private val researchRepositoryHosts = setOf(
        "pubmed.ncbi.nlm.nih.gov",
        "clinicaltrials.gov",
        "cochranelibrary.com",
        "arxiv.org",
        "europepmc.org",
        "biorxiv.org",
        "medrxiv.org",
        "doi.org",
    )
    private val publicHealthHosts = setOf("nia.nih.gov", "nih.gov", "who.int", "fda.gov")

    fun assess(sources: List<ResearchSource>): String {
        val sourceLines = sources.take(ResearchRunner.MAX_SOURCES).map { source ->
            val host = runCatching { URI(source.url).host?.lowercase(Locale.ROOT) }.getOrNull()
            val hostCue = host?.let(::classifyHost) ?: "host could not be classified"
            val metadataCues = buildList {
                if (!source.author.isNullOrBlank()) add("publisher-declared author present")
                if (!source.publishedAt.isNullOrBlank()) add("publisher-declared publication date present")
                if (!source.lastModified.isNullOrBlank()) add("publisher-declared or server last-modified date present")
            }
            val details = metadataCues.ifEmpty { listOf("no author or publication-date metadata detected") }
            "• ${host ?: "unknown host"}: $hostCue; ${details.joinToString(", ")}"
        }
        return buildString {
            append("Automated source-review cues (not a trust or accuracy rating): host categories are fixed heuristics, and publisher metadata can be missing or incorrect. Open the pages before approving these findings.")
            if (sourceLines.isNotEmpty()) append("\n").append(sourceLines.joinToString("\n"))
        }
    }

    private fun classifyHost(host: String): String = when {
        publicHealthHosts.any { host == it || host.endsWith(".$it") } -> "configured public-health agency"
        host == "clinicaltrials.gov" || host.endsWith(".clinicaltrials.gov") -> "configured research database or trial registry"
        host == "cochranelibrary.com" || host.endsWith(".cochranelibrary.com") -> "configured systematic-review library"
        officialDocumentationHosts.any { host == it || host.endsWith(".$it") } -> "configured official-documentation host"
        researchRepositoryHosts.any { host == it || host.endsWith(".$it") } -> "configured research repository or index host"
        isGovernmentDomain(host) -> "government-domain cue"
        isAcademicDomain(host) -> "academic-domain cue"
        else -> "other public web host; publisher authority is unclassified"
    }

    private fun isGovernmentDomain(host: String): Boolean =
        host.endsWith(".gov") || host.startsWith("gov.") || host.contains(".gov.")

    private fun isAcademicDomain(host: String): Boolean =
        host.endsWith(".edu") || host.contains(".edu.") || host.contains(".ac.")
}

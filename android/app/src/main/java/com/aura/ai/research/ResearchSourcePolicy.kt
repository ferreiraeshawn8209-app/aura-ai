package com.aura.ai.research

import java.net.URI
import java.util.Locale

internal data class ResearchCandidate(val title: String, val url: String)

/** Limits research to distinct public-looking HTTPS search results and citations actually fetched. */
internal object ResearchSourcePolicy {
    private val urlPattern = Regex("https://[^\\s<>\\\"\\])]+", RegexOption.IGNORE_CASE)

    fun extractCandidates(
        searchText: String,
        limit: Int = 2,
        excludedHosts: Set<String> = emptySet(),
        allowedHosts: Set<String>? = null,
    ): List<ResearchCandidate> {
        val seenHosts = mutableSetOf<String>()
        val excluded = excludedHosts.map { it.lowercase(Locale.ROOT) }.toSet()
        val allowed = allowedHosts?.map { it.lowercase(Locale.ROOT) }?.toSet()
        return urlPattern.findAll(searchText).mapNotNull { match ->
            val url = match.value.trimEnd('.', ',', ';', ')')
            val parsed = runCatching { URI(url) }.getOrNull() ?: return@mapNotNull null
            val host = parsed.host?.lowercase(Locale.ROOT) ?: return@mapNotNull null
            if (
                !parsed.scheme.equals("https", ignoreCase = true) || host == "duckduckgo.com" ||
                host in excluded ||
                (allowed != null && allowed.none { host == it || host.endsWith(".$it") }) ||
                !seenHosts.add(host)
            ) {
                return@mapNotNull null
            }
            val urlLineStart = searchText.lastIndexOf('\n', match.range.first).let { if (it < 0) 0 else it + 1 }
            val titleLineEnd = (urlLineStart - 1).coerceAtLeast(0)
            val titleLineStart = searchText.lastIndexOf('\n', (titleLineEnd - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
            val title = searchText.substring(titleLineStart, titleLineEnd)
                .replace(Regex("^\\s*\\d+\\.\\s*"), "")
                .trim().take(180).ifBlank { host }
            ResearchCandidate(title, url)
        }.take(limit.coerceIn(1, 2)).toList()
    }

    fun allowedCitations(citations: List<String>, allowedUrls: Set<String>): List<String> =
        citations.map(String::trim).filter { it in allowedUrls }.distinct()
}

package com.aura.ai.research

import java.net.URI
import java.util.Locale

/** Selects one relevant content URL from the site's own sitemap for a daily SEO review. */
internal object WebsiteSeoSitemapPolicy {
    private val urlPattern = Regex("https://[^\\s<>\\\"']+", RegexOption.IGNORE_CASE)
    private val nonPageExtension = Regex("\\.(?:xml|json|css|js|png|jpe?g|gif|svg|webp|ico|pdf|zip|mp[34])$", RegexOption.IGNORE_CASE)
    private val ignoredPhraseWords = setOf("a", "an", "and", "for", "in", "near", "of", "on", "the", "to", "with")

    fun selectRelevantPage(sitemapText: String, goal: WebsiteSeoGoal): String? {
        val phraseWords = goal.searchPhrase
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .split(Regex("\\s+"))
            .filter { it.length > 1 && it !in ignoredPhraseWords }
            .toSet()
        if (phraseWords.isEmpty()) return null

        return urlPattern.findAll(sitemapText)
            .mapNotNull { match ->
                val url = match.value.trimEnd('.', ',', ';', ')', ']', '}')
                val uri = runCatching { URI(url) }.getOrNull() ?: return@mapNotNull null
                val host = uri.host?.lowercase(Locale.ROOT) ?: return@mapNotNull null
                if (
                    !isSameSiteHost(host, goal.host) ||
                    !uri.scheme.equals("https", ignoreCase = true) ||
                    uri.userInfo != null || uri.port !in listOf(-1, 443) ||
                    uri.rawQuery != null || uri.rawFragment != null
                ) return@mapNotNull null

                val path = uri.normalize().path.orEmpty().trimEnd('/')
                if (path.isBlank() || nonPageExtension.containsMatchIn(path)) return@mapNotNull null
                val pathWords = path.lowercase(Locale.ROOT)
                    .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
                    .split(Regex("\\s+"))
                    .toSet()
                val score = phraseWords.count { it in pathWords }
                if (score == 0) return@mapNotNull null
                score to uri.normalize().toASCIIString()
            }
            .maxByOrNull { it.first }
            ?.second
    }

    fun isSameSite(url: String, websiteHost: String): Boolean {
        val host = runCatching { URI(url).host?.lowercase(Locale.ROOT) }.getOrNull() ?: return false
        return isSameSiteHost(host, websiteHost)
    }

    private fun isSameSiteHost(candidateHost: String, websiteHost: String): Boolean {
        val host = candidateHost.lowercase(Locale.ROOT)
        val site = websiteHost.lowercase(Locale.ROOT)
        return host == site || host == "www.$site" || (site.startsWith("www.") && host == site.removePrefix("www."))
    }
}

package com.aura.ai.research

import java.net.URI
import java.util.Locale

internal data class WebsiteSeoGoal(
    val websiteUrl: String,
    val host: String,
    val origin: String,
    val searchPhrase: String,
)

/** Stores a website SEO goal in the existing daily research goal table. */
internal object WebsiteSeoGoalPolicy {
    private const val PREFIX = "AURA_SEO_V1\n"
    private const val MAX_URL_LENGTH = 220
    private const val MAX_PHRASE_LENGTH = 100

    fun createTopic(websiteUrl: String, searchPhrase: String): String? {
        val url = websiteUrl.trim()
        val phrase = searchPhrase.trim().replace(Regex("\\s+"), " ")
        val parsed = runCatching { URI(url) }.getOrNull() ?: return null
        val host = parsed.host?.lowercase(Locale.ROOT) ?: return null
        val isIpLiteral = host.contains(':') || host.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}"))
        if (
            url.length > MAX_URL_LENGTH ||
            !parsed.scheme.equals("https", ignoreCase = true) ||
            host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local") ||
            isIpLiteral || !host.contains('.') || parsed.userInfo != null || parsed.port !in listOf(-1, 443) ||
            parsed.rawQuery != null || parsed.rawFragment != null ||
            phrase.length !in 2..MAX_PHRASE_LENGTH || '\n' in phrase || '|' in phrase
        ) return null

        val normalizedUrl = parsed.normalize().toASCIIString().trimEnd('/').ifBlank { url }
        return "$PREFIX$normalizedUrl\n$phrase"
    }

    fun parseTopic(topic: String): WebsiteSeoGoal? {
        if (!topic.startsWith(PREFIX)) return null
        val payload = topic.removePrefix(PREFIX)
        val separator = payload.indexOf('\n')
        if (separator <= 0 || separator == payload.lastIndex) return null
        val websiteUrl = payload.substring(0, separator)
        val searchPhrase = payload.substring(separator + 1)
        val validatedTopic = createTopic(websiteUrl, searchPhrase) ?: return null
        if (validatedTopic != topic) return null
        val parsed = runCatching { URI(websiteUrl) }.getOrNull() ?: return null
        val host = parsed.host?.lowercase(Locale.ROOT) ?: return null
        return WebsiteSeoGoal(
            websiteUrl = websiteUrl,
            host = host,
            origin = "https://$host",
            searchPhrase = searchPhrase,
        )
    }

    fun displayTitle(topic: String): String {
        val goal = parseTopic(topic) ?: return topic
        return "Daily SEO: ${goal.host} · ${goal.searchPhrase}"
    }
}

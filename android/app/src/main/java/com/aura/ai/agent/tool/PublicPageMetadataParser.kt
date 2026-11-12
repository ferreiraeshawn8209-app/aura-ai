package com.aura.ai.agent.tool

internal data class PublicPageMetadata(
    val title: String? = null,
    val author: String? = null,
    val publishedAt: String? = null,
    val lastModified: String? = null,
    val documentTitle: String? = null,
    val description: String? = null,
    val canonicalUrl: String? = null,
    val robots: String? = null,
    val h1Count: Int = 0,
    val hasViewport: Boolean = false,
    val hasStructuredData: Boolean = false,
)

/** Extracts publisher-declared HTML metadata as review cues, never as verified facts. */
internal object PublicPageMetadataParser {
    private val metaTags = Regex("(?is)<meta\\b[^>]*>")
    private val linkTags = Regex("(?is)<link\\b[^>]*>")
    private val attributes = Regex("""([A-Za-z_:][-A-Za-z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
    private val titleTag = Regex("(?is)<title\\b[^>]*>(.*?)</title\\s*>")
    private val h1Tag = Regex("(?is)<h1\\b[^>]*>")
    private val structuredDataTag = Regex("(?is)<script\\b[^>]*type\\s*=\\s*(['\"])application/ld\\+json\\1")

    fun parse(
        html: String,
        lastModifiedHeader: String? = null,
        robotsHeader: String? = null,
    ): PublicPageMetadata {
        val tags = metaTags.findAll(html).mapNotNull { match ->
            val values = attributes.findAll(match.value).associate { attribute ->
                val value = listOfNotNull(attribute.groups[2]?.value, attribute.groups[3]?.value, attribute.groups[4]?.value)
                    .firstOrNull().orEmpty()
                attribute.groups[1]?.value?.lowercase() to value
            }
            val key = (values["name"] ?: values["property"] ?: values["itemprop"]).orEmpty().lowercase()
            val content = values["content"]?.let(::clean)
            key.takeIf(String::isNotBlank)?.let { it to content }
        }.toList()

        fun valueFor(vararg keys: String): String? = tags.firstNotNullOfOrNull { (key, value) ->
            value?.takeIf { key in keys && it.isNotBlank() }
        }

        val documentTitle = titleTag.find(html)?.groupValues?.getOrNull(1)?.let(::clean)
        val canonicalUrl = linkTags.findAll(html).firstNotNullOfOrNull { match ->
            val values = attributes.findAll(match.value).associate { attribute ->
                val value = listOfNotNull(attribute.groups[2]?.value, attribute.groups[3]?.value, attribute.groups[4]?.value)
                    .firstOrNull().orEmpty()
                attribute.groups[1]?.value?.lowercase() to value
            }
            val rel = values["rel"].orEmpty().split(Regex("\\s+")).map { it.lowercase() }
            values["href"]?.takeIf { "canonical" in rel && it.isNotBlank() }?.let(::clean)
        }
        return PublicPageMetadata(
            title = valueFor("og:title", "twitter:title") ?: documentTitle,
            author = valueFor("author", "article:author", "citation_author", "dc.creator", "dcterms.creator"),
            publishedAt = valueFor(
                "article:published_time", "og:published_time", "citation_publication_date", "datepublished", "date", "pubdate",
            ),
            lastModified = valueFor("article:modified_time", "og:updated_time", "datemodified", "last-modified")
                ?: lastModifiedHeader?.let(::clean),
            documentTitle = documentTitle,
            description = valueFor("description") ?: valueFor("og:description", "twitter:description"),
            canonicalUrl = canonicalUrl,
            robots = valueFor("robots", "googlebot", "bingbot") ?: robotsHeader?.let(::clean),
            h1Count = h1Tag.findAll(html).count(),
            hasViewport = tags.any { it.first == "viewport" },
            hasStructuredData = structuredDataTag.containsMatchIn(html),
        )
    }

    private fun clean(value: String): String = value
        .replace(Regex("(?is)<[^>]+>"), " ")
        .replace(Regex("(?i)&amp;"), "&")
        .replace(Regex("(?i)&quot;"), "\"")
        .replace(Regex("(?i)&#39;|&apos;"), "'")
        .replace(Regex("(?i)&lt;"), "<")
        .replace(Regex("(?i)&gt;"), ">")
        .replace(Regex("(?i)&#(x[0-9a-f]+|[0-9]+);")) { match ->
            val entity = match.groupValues[1]
            val codePoint = runCatching {
                if (entity.startsWith("x", true)) entity.drop(1).toInt(16) else entity.toInt()
            }.getOrNull()
            if (codePoint != null && Character.isValidCodePoint(codePoint)) String(Character.toChars(codePoint)) else " "
        }
        .replace(Regex("[\\u0000-\\u001f\\u007f]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(200)
}

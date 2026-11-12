package com.aura.ai.agent.tool

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicPageMetadataParserTest {
    @Test
    fun readsPublisherMetadataAcrossCommonAttributeOrdersAndQuotes() {
        val metadata = PublicPageMetadataParser.parse(
            """<html><head><title>Fallback title</title>
                |<meta content="Official &amp; clear guide" property="og:title">
                |<meta name='author' content='A. Writer'>
                |<meta property="article:published_time" content="2026-08-12">
                |</head></html>""".trimMargin(),
            lastModifiedHeader = "Wed, 14 Aug 2026 10:00:00 GMT",
        )

        assertEquals("Official & clear guide", metadata.title)
        assertEquals("A. Writer", metadata.author)
        assertEquals("2026-08-12", metadata.publishedAt)
        assertEquals("Wed, 14 Aug 2026 10:00:00 GMT", metadata.lastModified)
    }

    @Test
    fun stripsControlCharactersAndBoundsPublisherSuppliedValues() {
        val metadata = PublicPageMetadataParser.parse(
            "<meta name=author content='${"x".repeat(199)}\u0000z'>",
        )

        assertEquals(200, metadata.author?.length)
        assertTrue(metadata.author.orEmpty().none(Char::isISOControl))
    }

    @Test
    fun extractsUsefulSeoSignalsWithoutTreatingThemAsVerifiedClaims() {
        val metadata = PublicPageMetadataParser.parse(
            """<html><head>
                |<title>Wedding DJ Cape Town</title>
                |<meta name="description" content="Music and DJ hire for weddings">
                |<meta name="robots" content="index,follow">
                |<meta name="viewport" content="width=device-width, initial-scale=1">
                |<link href="https://example.com/weddings" rel="canonical">
                |<script type="application/ld+json">{"@type":"LocalBusiness"}</script>
                |</head><body><h1>Wedding DJ Hire</h1></body></html>""".trimMargin(),
        )

        assertEquals("Wedding DJ Cape Town", metadata.documentTitle)
        assertEquals("Music and DJ hire for weddings", metadata.description)
        assertEquals("index,follow", metadata.robots)
        assertEquals("https://example.com/weddings", metadata.canonicalUrl)
        assertEquals(1, metadata.h1Count)
        assertTrue(metadata.hasViewport)
        assertTrue(metadata.hasStructuredData)
    }

    @Test
    fun readsIndexingDirectivesFromTheResponseHeaderWhenNoMetaTagExists() {
        val metadata = PublicPageMetadataParser.parse(
            "<html><head><title>Page</title></head><body><h1>Page</h1></body></html>",
            robotsHeader = "noindex, nofollow",
        )

        assertEquals("noindex, nofollow", metadata.robots)
    }
}

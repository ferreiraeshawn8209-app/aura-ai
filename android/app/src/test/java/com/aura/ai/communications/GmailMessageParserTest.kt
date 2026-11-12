package com.aura.ai.communications

import org.junit.Test
import java.util.Base64
import kotlin.test.assertEquals

class GmailMessageParserTest {
    @Test
    fun extractsHeadersAndNestedPlainTextBody() {
        val encodedBody = Base64.getUrlEncoder().withoutPadding().encodeToString("Hello from the client".toByteArray())
        val payload = GmailPayload(
            mimeType = "multipart/mixed",
            headers = listOf(
                GmailHeader("From", "client@example.com"),
                GmailHeader("Subject", "Project update"),
                GmailHeader("Date", "Fri, 9 Oct 2026 12:00:00 +0200"),
            ),
            parts = listOf(
                GmailPayload(
                    mimeType = "multipart/alternative",
                    parts = listOf(GmailPayload(mimeType = "text/plain", body = GmailBody(encodedBody))),
                ),
            ),
        )

        val message = GmailMessageParser.parse(GmailMessagePayload(id = "abc123", snippet = "Hello", payload = payload))

        assertEquals("client@example.com", message.from)
        assertEquals("Project update", message.subject)
        assertEquals("Fri, 9 Oct 2026 12:00:00 +0200", message.date)
        assertEquals("Hello from the client", message.body)
    }

    @Test
    fun fallsBackToSnippetAndCapsBodyLength() {
        val longBody = "x".repeat(7_000)
        val encodedBody = Base64.getUrlEncoder().withoutPadding().encodeToString(longBody.toByteArray())
        val payload = GmailPayload(mimeType = "text/plain", body = GmailBody(encodedBody))

        val message = GmailMessageParser.parse(GmailMessagePayload(id = "abc123", snippet = "Short preview", payload = payload))

        assertEquals(5_000, message.body.length)
        assertEquals("Short preview", GmailMessageParser.parse(GmailMessagePayload(id = "no-body", snippet = "Short preview")).body)
    }

    @Test
    fun extractsReadableTextFromHtmlOnlyMessageAndDropsScriptAndStyleContent() {
        val html = """<html><head><style>.hidden { display:none }</style></head><body>
            <p>Hello&nbsp;<b>World</b><br>Line &#x32; &amp; co</p>
            <script>stealCredentials()</script></body></html>""".trimIndent()
        val encodedBody = Base64.getUrlEncoder().withoutPadding().encodeToString(html.toByteArray())
        val payload = GmailPayload(mimeType = "text/html", body = GmailBody(encodedBody))

        val message = GmailMessageParser.parse(
            GmailMessagePayload(id = "html-only", snippet = "Short preview", payload = payload),
        )

        assertEquals("Hello World\nLine 2 & co", message.body)
    }
}

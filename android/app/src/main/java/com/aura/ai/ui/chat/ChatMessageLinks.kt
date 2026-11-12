package com.aura.ai.ui.chat

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import java.net.URI

internal object ChatMessageLinks {
    private val urlPattern = Regex("https://[^\\s<>()]+", RegexOption.IGNORE_CASE)
    private val markdownLinkPattern = Regex("\\[([^\\]]{1,200})\\]\\((https://[^\\s<>()]+)\\)", RegexOption.IGNORE_CASE)
    private val trailingPunctuation = setOf('.', ',', ';', ':', '!', '?')

    fun annotated(text: String): AnnotatedString = buildAnnotatedString {
        var cursor = 0
        while (cursor < text.length) {
            val markdownMatch = markdownLinkPattern.find(text, cursor)
                ?.takeIf { safeHttpsUrl(it.groupValues[2]) != null }
            val rawMatch = urlPattern.find(text, cursor)
            if (markdownMatch != null && (rawMatch == null || markdownMatch.range.first <= rawMatch.range.first)) {
                append(text.substring(cursor, markdownMatch.range.first))
                val safeUrl = safeHttpsUrl(markdownMatch.groupValues[2])
                if (safeUrl == null) {
                    append(markdownMatch.value)
                } else {
                    withLink(link(safeUrl)) { append(markdownMatch.groupValues[1]) }
                }
                cursor = markdownMatch.range.last + 1
                continue
            }

            if (rawMatch == null) {
                append(text.substring(cursor))
                break
            }
            append(text.substring(cursor, rawMatch.range.first))
            val raw = rawMatch.value
            val punctuationStart = raw.indexOfLast { it !in trailingPunctuation } + 1
            val candidate = raw.substring(0, punctuationStart)
            val punctuation = raw.substring(punctuationStart)
            val safeUrl = safeHttpsUrl(candidate)
            if (safeUrl == null) append(raw)
            else withLink(link(safeUrl)) { append(candidate) }
            append(punctuation)
            cursor = rawMatch.range.last + 1
        }
    }

    private fun link(url: String) = LinkAnnotation.Url(
        url,
        styles = TextLinkStyles(
            SpanStyle(color = Color(0xFF81D8C8), textDecoration = TextDecoration.Underline),
        ),
    )

    private fun safeHttpsUrl(value: String): String? = runCatching { URI(value) }
        .getOrNull()
        ?.takeIf {
            it.scheme.equals("https", ignoreCase = true) &&
                !it.host.isNullOrBlank() &&
                it.rawUserInfo == null
        }
        ?.toASCIIString()
}

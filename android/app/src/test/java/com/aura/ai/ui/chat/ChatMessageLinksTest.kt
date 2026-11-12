package com.aura.ai.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMessageLinksTest {
    @Test
    fun annotatesHttpsSourcesAndLeavesSentencePunctuationOutsideTheLink() {
        val text = ChatMessageLinks.annotated("Source: https://example.org/page.")
        val start = "Source: ".length
        val annotation = text.getLinkAnnotations(start, start + 1).single()

        assertEquals("Source: https://example.org/page.", text.text)
        assertEquals("https://example.org/page", (annotation.item as androidx.compose.ui.text.LinkAnnotation.Url).url)
        assertTrue(annotation.end < text.text.length)
        assertEquals('.', text.text[annotation.end])
    }

    @Test
    fun markdownLinkTitleIsClickableAndTheDestinationIsHiddenFromTheMessage() {
        val text = ChatMessageLinks.annotated("Read [Android docs](https://developer.android.com/guide).")
        val titleStart = "Read ".length
        val annotation = text.getLinkAnnotations(titleStart, titleStart + "Android docs".length).single()

        assertEquals("Read Android docs.", text.text)
        assertEquals(
            "https://developer.android.com/guide",
            (annotation.item as androidx.compose.ui.text.LinkAnnotation.Url).url,
        )
        assertEquals('.', text.text[annotation.end])
    }

    @Test
    fun unsafeOrMalformedLinksDoNotBecomeClickable() {
        val annotated = ChatMessageLinks.annotated("javascript:alert(1) https:///missing-host")

        assertTrue(annotated.getLinkAnnotations(0, annotated.length).isEmpty())
    }
}

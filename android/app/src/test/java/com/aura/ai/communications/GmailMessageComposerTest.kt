package com.aura.ai.communications

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertTrue

class GmailMessageComposerTest {
    @Test
    fun `creates base64url encoded utf8 mime email`() {
        val raw = GmailMessageComposer.encode("client@example.com", "Résumé update", "Hello,\nThanks — Aura")
        val mime = Base64.getUrlDecoder().decode(raw).toString(Charsets.UTF_8)

        assertTrue(mime.startsWith("To: client@example.com\r\n"))
        assertTrue(mime.contains("Subject: =?UTF-8?B?"))
        assertTrue(mime.contains("Content-Type: text/plain; charset=UTF-8\r\n"))
        assertTrue(mime.contains("Content-Transfer-Encoding: base64\r\n\r\n"))
        val encodedBody = mime.substringAfter("Content-Transfer-Encoding: base64\r\n\r\n")
        val body = Base64.getMimeDecoder().decode(encodedBody).toString(Charsets.UTF_8)
        assertTrue(body.contains("Hello,\r\nThanks — Aura"))
    }
}

package com.aura.ai.agent

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GmailSendCommandRouterTest {
    @Test
    fun `routes an explicit complete send email command`() {
        val step = GmailSendCommandRouter.route(
            "Send email to client@example.com subject: Project update body: We are on schedule.",
        )

        assertEquals("send_gmail_email", step?.tool)
        assertEquals(
            mapOf(
                "recipient" to "client@example.com",
                "subject" to "Project update",
                "body" to "We are on schedule.",
            ),
            step?.args,
        )
    }

    @Test
    fun `does not route incomplete email instructions to the send tool`() {
        assertNull(GmailSendCommandRouter.route("Send an email to client@example.com about the project"))
        assertNull(GmailSendCommandRouter.route("Draft an email to client@example.com subject: Update body: Hello"))
    }

    @Test
    fun `keeps body word in subject and message text intact`() {
        val step = GmailSendCommandRouter.route(
            "Send email to client@example.com subject: Body of work update body: The message is ready.",
        )

        assertEquals("Body of work update", step?.args?.get("subject"))
        assertEquals("The message is ready.", step?.args?.get("body"))
    }

    @Test
    fun `requires an explicit body or message field delimiter`() {
        assertNull(
            GmailSendCommandRouter.route(
                "Send email to client@example.com subject: Project message the update is ready",
            ),
        )
    }
}

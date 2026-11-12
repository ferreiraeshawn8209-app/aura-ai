package com.aura.ai.agent

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CommunicationCommandRouterTest {
    @Test
    fun routesLatestEmailToGmail() {
        val steps = CommunicationCommandRouter.route("Read my latest email")

        assertEquals("read_gmail_inbox", steps?.single()?.tool)
        assertEquals(mapOf("limit" to "1"), steps?.single()?.args)
    }

    @Test
    fun keepsExplicitNotificationPreviewRequestOnThePreviewTool() {
        val steps = CommunicationCommandRouter.route("Read my email notification previews")

        assertEquals("read_recent_message_previews", steps?.single()?.tool)
    }

    @Test
    fun handlesCombinedEmailAndTextRequestWithBothTools() {
        val steps = CommunicationCommandRouter.route("Read my SMS and emails")

        assertEquals(listOf("read_gmail_inbox", "read_recent_message_previews"), steps?.map { it.tool })
        assertEquals(listOf(0, 1), steps?.map { it.index })
    }

    @Test
    fun leavesSpecificSenderSearchForPlannerToTranslate() {
        assertNull(CommunicationCommandRouter.route("Find emails from Alex"))
    }
}

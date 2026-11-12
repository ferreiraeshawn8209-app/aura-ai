package com.aura.ai.ui.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPermissionActionPolicyTest {
    @Test
    fun offersAssistantAccessForCallSmsAndContactPermissionErrors() {
        listOf(
            "Phone call access is off. Enable it in More > Assistant access.",
            "SMS access is off. Enable it in More > Assistant access.",
            "Contacts access is off. Enable it in More > Assistant access.",
        ).forEach { message ->
            assertTrue(ChatPermissionActionPolicy.shouldOfferAssistantAccess(isError = true, message = message))
        }
    }

    @Test
    fun doesNotOfferAssistantAccessForSuccessfulOrUnrelatedResponses() {
        assertFalse(ChatPermissionActionPolicy.shouldOfferAssistantAccess(isError = false, message = "Phone call access is off"))
        assertFalse(ChatPermissionActionPolicy.shouldOfferAssistantAccess(isError = true, message = "I couldn't find that contact."))
    }
}

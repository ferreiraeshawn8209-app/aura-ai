package com.aura.ai.agent.tool

import com.aura.ai.communications.ContactLookup
import com.aura.ai.communications.ContactPhone
import com.aura.ai.communications.PhoneContactRepository
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ContactActionToolsTest {
    @Test
    fun callDoesNotProceedWhenContactNameIsAmbiguous() = runTest {
        val contacts = mock<PhoneContactRepository>()
        val call = mock<StartPhoneCallTool>()
        whenever(contacts.lookup("Alex", "", "")).thenReturn(ContactLookup.Ambiguous(listOf("Alex Brown", "Alex Jones")))

        val result = CallContactTool(contacts, call).execute(mapOf("contact_name" to "Alex"))

        assertFalse(result.success)
        assertTrue(result.error.orEmpty().contains("Several saved contact"))
        verify(call, never()).execute(any())
    }

    @Test
    fun textDoesNotSendWhenContactAccessIsMissing() = runTest {
        val contacts = mock<PhoneContactRepository>()
        val send = mock<SendTextMessageTool>()
        whenever(contacts.lookup("Alex", "", "")).thenReturn(ContactLookup.NoPermission)

        val result = TextSavedContactTool(contacts, send).execute(
            mapOf("contact_name" to "Alex", "message" to "I am on my way."),
        )

        assertFalse(result.success)
        assertTrue(result.error.orEmpty().contains("Contacts access is off"))
        verify(send, never()).execute(any())
    }

    @Test
    fun whatsappMessageForNamedContactOpensPreparedMessageForReview() = runTest {
        val contacts = mock<PhoneContactRepository>()
        val compose = mock<ComposeWhatsAppMessageTool>()
        whenever(contacts.lookup("Alex Smith", "", "")).thenReturn(
            ContactLookup.Found("Alex Smith", ContactPhone("+27 82 123 4567", "Mobile")),
        )
        whenever(compose.execute(mapOf("phone_number" to "+27 82 123 4567", "message" to "I have arrived")))
            .thenReturn(ToolResult(true, "WhatsApp opened."))

        val result = WhatsAppSavedContactTool(contacts, compose).execute(
            mapOf("contact_name" to "Alex Smith", "message" to "I have arrived"),
        )

        assertTrue(result.success)
        assertTrue(result.output.contains("tap Send"))
        verify(compose).execute(mapOf("phone_number" to "+27 82 123 4567", "message" to "I have arrived"))
    }

    @Test
    fun whatsappMessageDoesNotOpenWhenContactIsAmbiguous() = runTest {
        val contacts = mock<PhoneContactRepository>()
        val compose = mock<ComposeWhatsAppMessageTool>()
        whenever(contacts.lookup("Alex", "", "")).thenReturn(ContactLookup.Ambiguous(listOf("Alex Brown · Mobile ending 1234", "Alex Jones · Mobile ending 5678")))

        val result = WhatsAppSavedContactTool(contacts, compose).execute(
            mapOf("contact_name" to "Alex", "message" to "I have arrived"),
        )

        assertFalse(result.success)
        verify(compose, never()).execute(any())
    }
}

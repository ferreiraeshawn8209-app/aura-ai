package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppCommandRouterTest {
    @Test
    fun opensOnlyForAnExplicitWhatsAppLaunchCommand() {
        val step = WhatsAppCommandRouter.route("Please open WhatsApp")

        assertEquals("open_whatsapp", step?.tool)
        assertTrue(step?.args.isNullOrEmpty())
        assertNull(WhatsAppCommandRouter.route("How does WhatsApp work?"))
    }

    @Test
    fun preparesExactMessageForAnInternationalPhoneNumber() {
        val step = WhatsAppCommandRouter.route("Send a WhatsApp message to +27 82 123 4567 saying I'm on my way")

        assertEquals("compose_whatsapp_message", step?.tool)
        assertEquals(mapOf("phone_number" to "+27 82 123 4567", "message" to "I'm on my way"), step?.args)
        assertTrue(step?.verify.orEmpty().contains("tap Send"))
    }

    @Test
    fun preparesExactMessageForNamedContact() {
        val step = WhatsAppCommandRouter.route("WhatsApp message to Alex Smith saying Please call me")

        assertEquals("compose_whatsapp_saved_contact", step?.tool)
        assertEquals("Alex Smith", step?.args?.get("contact_name"))
        assertEquals("Please call me", step?.args?.get("message"))
    }

    @Test
    fun supportsNaturalTextOnWhatsAppWording() {
        val step = WhatsAppCommandRouter.route("Text Alex Smith on WhatsApp saying I have arrived")

        assertEquals("compose_whatsapp_saved_contact", step?.tool)
        assertEquals("Alex Smith", step?.args?.get("contact_name"))
        assertEquals("I have arrived", step?.args?.get("message"))
    }

    @Test
    fun supportsSendAMessageToContactOnWhatsAppWording() {
        val step = WhatsAppCommandRouter.route("Send a message to Alex Smith on WhatsApp saying I have arrived")

        assertEquals("compose_whatsapp_saved_contact", step?.tool)
        assertEquals("Alex Smith", step?.args?.get("contact_name"))
        assertEquals("I have arrived", step?.args?.get("message"))
    }

    @Test
    fun refusesMessagesWithoutAnExplicitBodyOrRecipient() {
        assertNull(WhatsAppCommandRouter.route("Send a WhatsApp message to Alex"))
        assertNull(WhatsAppCommandRouter.route("WhatsApp message saying hello"))
    }
}

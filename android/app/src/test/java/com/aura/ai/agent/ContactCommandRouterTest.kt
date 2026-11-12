package com.aura.ai.agent

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ContactCommandRouterTest {
    @Test
    fun routesNamedCallAndRequestedPhoneType() {
        val step = ContactCommandRouter.callContactStep("Call my client John Smith on his mobile")

        assertEquals("call_saved_contact", step?.tool)
        assertEquals(mapOf("contact_name" to "John Smith", "phone_type" to "mobile", "phone_ending" to ""), step?.args)
    }

    @Test
    fun routesCallByPhoneLabelAndLastDigits() {
        val step = ContactCommandRouter.callContactStep("Call Alex mobile ending 1234")

        assertEquals(
            mapOf("contact_name" to "Alex", "phone_type" to "mobile", "phone_ending" to "1234"),
            step?.args,
        )
    }

    @Test
    fun leavesExplicitPhoneNumberForTheNumberCallingTool() {
        val step = ContactCommandRouter.callContactStep("Call +1 202 555 0184")

        assertNull(step)
    }

    @Test
    fun routesNamedTextWithTheExactMessage() {
        val step = ContactCommandRouter.textContactStep("Text John Smith saying I'm running late")

        assertEquals("text_saved_contact", step?.tool)
        assertEquals(
            mapOf("contact_name" to "John Smith", "phone_type" to "", "phone_ending" to "", "message" to "I'm running late"),
            step?.args,
        )
    }

    @Test
    fun supportsNaturalSendATextToNameWording() {
        val step = ContactCommandRouter.textContactStep("Send a text to Alex saying I will call you back")

        assertEquals("Alex", step?.args?.get("contact_name"))
        assertEquals("I will call you back", step?.args?.get("message"))
    }

    @Test
    fun routesTextByPhoneLabelAndLastDigits() {
        val step = ContactCommandRouter.textContactStep("Text Alex on mobile ending 1234 saying I'm running late")

        assertEquals("Alex", step?.args?.get("contact_name"))
        assertEquals("mobile", step?.args?.get("phone_type"))
        assertEquals("1234", step?.args?.get("phone_ending"))
        assertEquals("I'm running late", step?.args?.get("message"))
    }

    @Test
    fun leavesExplicitNumberTextForTheNumberSmsTool() {
        val step = ContactCommandRouter.textContactStep("Text +1 202 555 0184 saying I'm running late")

        assertNull(step)
    }
}

package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneHardwareCommandRouterTest {
    @Test
    fun routesClearFlashlightCommandsIncludingWakePhrase() {
        assertEquals(
            mapOf("action" to "flashlight_on"),
            PhoneHardwareCommandRouter.route("Yo yo yo, turn on my phone flashlight")?.args,
        )
        assertEquals(
            mapOf("action" to "flashlight_off"),
            PhoneHardwareCommandRouter.route("Could you disable the torch, please?")?.args,
        )
    }

    @Test
    fun routesMediaVolumeReadAndExplicitPercentageChange() {
        assertEquals(
            mapOf("action" to "get_media_volume"),
            PhoneHardwareCommandRouter.route("What's my media volume?")?.args,
        )
        assertEquals(
            mapOf("action" to "set_media_volume", "percent" to "45"),
            PhoneHardwareCommandRouter.route("Please set my media volume to 45 percent")?.args,
        )
    }

    @Test
    fun doesNotGuessForAmbiguousOrUnrelatedCommands() {
        assertNull(PhoneHardwareCommandRouter.route("Turn the volume down"))
        assertNull(PhoneHardwareCommandRouter.route("Is the flashlight on?"))
        assertNull(PhoneHardwareCommandRouter.route("Open the camera"))
        assertNull(PhoneHardwareCommandRouter.route("Set media volume to very loud"))
    }
}

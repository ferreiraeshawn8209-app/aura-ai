package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceStatusCommandRouterTest {
    @Test
    fun routesClearBatteryAndDeviceStatusRequests() {
        assertEquals(
            mapOf("device_status" to mapOf("require_battery" to "true")),
            DeviceStatusCommandRouter.route("Yo yo yo, what's my phone battery level?")
                ?.let { mapOf(it.tool.orEmpty() to it.args) },
        )
        assertEquals("device_status", DeviceStatusCommandRouter.route("Could you check the Android version, please?")?.tool)
        assertEquals(emptyMap<String, String>(), DeviceStatusCommandRouter.route("Could you check the Android version, please?")?.args)
        assertEquals("device_status", DeviceStatusCommandRouter.route("Yo yo yo, can you please check my battery?")?.tool)
        assertEquals("device_status", DeviceStatusCommandRouter.route("How much battery is left?")?.tool)
    }

    @Test
    fun leavesBatteryHealthAndOtherAmbiguousRequestsForConversation() {
        assertNull(DeviceStatusCommandRouter.route("How do I improve my battery health?"))
        assertNull(DeviceStatusCommandRouter.route("The battery drains when I use Aura."))
        assertNull(DeviceStatusCommandRouter.route("Is my phone hacked?"))
    }
}

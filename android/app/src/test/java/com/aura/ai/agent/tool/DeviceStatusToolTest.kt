package com.aura.ai.agent.tool

import android.content.Context
import android.os.BatteryManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class DeviceStatusToolTest {
    @Test
    fun `returns the phone battery percentage when Android provides it`() = runTest {
        val context = mock<Context>()
        val batteryManager = mock<BatteryManager>()
        whenever(context.getSystemService(Context.BATTERY_SERVICE)).thenReturn(batteryManager)
        whenever(batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)).thenReturn(64)

        val result = DeviceStatusTool(context).execute(mapOf("require_battery" to "true"))

        assertTrue(result.success)
        assertEquals("Phone battery is at 64%.", result.output)
    }

    @Test
    fun `fails an explicit battery request when Android has no percentage`() = runTest {
        val context = mock<Context>()
        val batteryManager = mock<BatteryManager>()
        whenever(context.getSystemService(Context.BATTERY_SERVICE)).thenReturn(batteryManager)
        whenever(batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)).thenReturn(-1)

        val result = DeviceStatusTool(context).execute(mapOf("require_battery" to "true"))

        assertFalse(result.success)
        assertEquals("Android could not read the phone's battery level right now.", result.error)
    }

    @Test
    fun `keeps general device status available when battery percentage is unsupported`() = runTest {
        val context = mock<Context>()
        val batteryManager = mock<BatteryManager>()
        whenever(context.getSystemService(Context.BATTERY_SERVICE)).thenReturn(batteryManager)
        whenever(batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)).thenReturn(-1)

        val result = DeviceStatusTool(context).execute(emptyMap())

        assertTrue(result.success)
        assertFalse(result.output.contains("Battery:"))
    }
}

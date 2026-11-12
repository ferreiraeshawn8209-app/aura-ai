package com.aura.ai.agent.tool

import com.aura.ai.androidcontrol.device.PhoneHardwareController
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class PhoneHardwareToolTest {
    @Test
    fun `turns flashlight on only for explicit on action`() = runTest {
        val hardware = mock<PhoneHardwareController>()

        val result = PhoneHardwareTool(hardware).execute(mapOf("action" to "flashlight_on"))

        assertTrue(result.success)
        assertTrue(result.output.contains("flashlight is on"))
        verify(hardware).setFlashlight(true)
        verify(hardware, never()).setFlashlight(false)
    }

    @Test
    fun `reports camera permission requirement when flashlight access is denied`() = runTest {
        val hardware = mock<PhoneHardwareController>()
        whenever(hardware.setFlashlight(true)).thenThrow(SecurityException("Enable flashlight access in More > Assistant access."))

        val result = PhoneHardwareTool(hardware).execute(mapOf("action" to "flashlight_on"))

        assertFalse(result.success)
        assertTrue(result.error.orEmpty().contains("Assistant access"))
    }

    @Test
    fun `reads the media stream volume`() = runTest {
        val hardware = mock<PhoneHardwareController>()
        whenever(hardware.getMediaVolumePercent()).thenReturn(35)

        val result = PhoneHardwareTool(hardware).execute(mapOf("action" to "get_media_volume"))

        assertTrue(result.success)
        assertEquals("Phone media volume is 35%.", result.output)
    }

    @Test
    fun `sets the requested media volume and reports observed level`() = runTest {
        val hardware = mock<PhoneHardwareController>()
        whenever(hardware.setMediaVolumePercent(60)).thenReturn(58)

        val result = PhoneHardwareTool(hardware).execute(
            mapOf("action" to "set_media_volume", "percent" to "60"),
        )

        assertTrue(result.success)
        assertEquals("Phone media volume is now 58%.", result.output)
        verify(hardware).setMediaVolumePercent(60)
    }

    @Test
    fun `rejects invalid volume before calling Android`() = runTest {
        val hardware = mock<PhoneHardwareController>()

        val missing = PhoneHardwareTool(hardware).execute(mapOf("action" to "set_media_volume"))
        val outOfRange = PhoneHardwareTool(hardware).execute(
            mapOf("action" to "set_media_volume", "percent" to "101"),
        )

        assertFalse(missing.success)
        assertFalse(outOfRange.success)
        verify(hardware, never()).setMediaVolumePercent(101)
    }

    @Test
    fun `rejects unknown hardware actions`() = runTest {
        val result = PhoneHardwareTool(mock()).execute(mapOf("action" to "take_photo"))

        assertFalse(result.success)
        assertTrue(result.error.orEmpty().contains("Choose flashlight_on"))
    }
}

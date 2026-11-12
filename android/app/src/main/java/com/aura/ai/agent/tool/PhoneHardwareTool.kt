package com.aura.ai.agent.tool

import com.aura.ai.androidcontrol.device.PhoneHardwareController
import javax.inject.Inject

class PhoneHardwareTool @Inject constructor(
    private val hardware: PhoneHardwareController,
) : Tool {
    override val name = "control_phone_hardware"
    override val description = "Control the phone's built-in flashlight or media volume after the user explicitly asks. Flashlight on/off requires Camera permission because Android uses it for the LED; Aura does not open the camera or capture photos/video. Volume controls affect the music/media stream only, not ringtone, alarm, or call volume."
    override val parameters = mapOf(
        "action" to "flashlight_on, flashlight_off, get_media_volume, or set_media_volume",
        "percent" to "Required for set_media_volume; integer from 0 to 100.",
    )

    override suspend fun execute(args: Map<String, String>): ToolResult {
        return when (args["action"]?.trim()?.lowercase()) {
            "flashlight_on" -> setFlashlight(enabled = true)
            "flashlight_off" -> setFlashlight(enabled = false)
            "get_media_volume" -> runCatching {
                ToolResult(true, "Phone media volume is ${hardware.getMediaVolumePercent()}%.")
            }.getOrElse { failure(it) }
            "set_media_volume" -> {
                val percent = args["percent"]?.toIntOrNull()
                    ?: return ToolResult(false, "", "Give a media volume from 0 to 100 percent.")
                if (percent !in 0..100) {
                    return ToolResult(false, "", "Choose a media volume from 0 to 100 percent.")
                }
                runCatching {
                    val actual = hardware.setMediaVolumePercent(percent)
                    ToolResult(true, "Phone media volume is now $actual%.")
                }.getOrElse { failure(it) }
            }
            else -> ToolResult(false, "", "Choose flashlight_on, flashlight_off, get_media_volume, or set_media_volume.")
        }
    }

    private fun setFlashlight(enabled: Boolean): ToolResult = runCatching {
        hardware.setFlashlight(enabled)
        ToolResult(true, if (enabled) "Phone flashlight is on." else "Phone flashlight is off.")
    }.getOrElse { error ->
        if (error is SecurityException) {
            ToolResult(false, "", error.message ?: "Enable flashlight access in More > Assistant access, then try again.")
        } else {
            failure(error)
        }
    }

    private fun failure(error: Throwable) = ToolResult(
        success = false,
        output = "",
        error = error.message ?: "Android could not change that phone setting.",
    )
}

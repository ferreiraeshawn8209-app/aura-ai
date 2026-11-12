package com.aura.ai.agent

/** Directly routes clear phone flashlight and media-volume commands without relying on model tool selection. */
internal object PhoneHardwareCommandRouter {
    private val wakePrefix = Regex("^(?:yo\\s*,?\\s+yo\\s*,?\\s+yo|hey\\s+aura|aura)\\s*[,!:.-]?\\s+", RegexOption.IGNORE_CASE)
    private val politePrefix = Regex("^(?:please|could you|can you|would you)\\s+", RegexOption.IGNORE_CASE)
    private val politeSuffix = Regex("\\s+please$", RegexOption.IGNORE_CASE)
    private val flashlightOn = Regex(
        "^(?:(?:turn|switch|put)\\s+on\\s+(?:(?:my|the)\\s+)?(?:phone\\s+)?(?:flashlight|torch)|" +
            "(?:turn|switch|put)\\s+(?:(?:my|the)\\s+)?(?:phone\\s+)?(?:flashlight|torch)\\s+on|" +
            "(?:enable|activate)\\s+(?:(?:my|the)\\s+)?(?:phone\\s+)?(?:flashlight|torch))$",
        RegexOption.IGNORE_CASE,
    )
    private val flashlightOff = Regex(
        "^(?:(?:turn|switch|put)\\s+off\\s+(?:(?:my|the)\\s+)?(?:phone\\s+)?(?:flashlight|torch)|" +
            "(?:turn|switch|put)\\s+(?:(?:my|the)\\s+)?(?:phone\\s+)?(?:flashlight|torch)\\s+off|" +
            "(?:disable|deactivate)\\s+(?:(?:my|the)\\s+)?(?:phone\\s+)?(?:flashlight|torch))$",
        RegexOption.IGNORE_CASE,
    )
    private val readMediaVolume = Regex(
        "^(?:what(?:'s| is)|check|read|get|tell me)\\s+(?:(?:my|the)\\s+)?(?:current\\s+)?(?:phone\\s+)?media\\s+volume(?:\\s+level)?(?:\\s+at)?$",
        RegexOption.IGNORE_CASE,
    )
    private val setMediaVolume = Regex(
        "^(?:set|change|adjust|turn)\\s+(?:(?:my|the)\\s+)?(?:phone\\s+)?media\\s+volume\\s+(?:(?:to|at)\\s+)?(\\d{1,3})\\s*(?:%|percent)?$",
        RegexOption.IGNORE_CASE,
    )

    fun route(text: String): PlanStep? {
        val request = text.trim()
            .replace(wakePrefix, "")
            .replace(politePrefix, "")
            .trim()
            .trimEnd('.', '!', '?')
            .replace(politeSuffix, "")
            .trim()
            .trimEnd('.', ',', '!', '?')

        val action = when {
            flashlightOn.matches(request) -> "flashlight_on"
            flashlightOff.matches(request) -> "flashlight_off"
            readMediaVolume.matches(request) -> "get_media_volume"
            else -> null
        }
        if (action != null) {
            val label = when (action) {
                "flashlight_on" -> "Turn on the phone flashlight"
                "flashlight_off" -> "Turn off the phone flashlight"
                else -> "Read the phone media volume"
            }
            return PlanStep(
                index = 0,
                description = label,
                tool = "control_phone_hardware",
                args = mapOf("action" to action),
                verify = "Android confirms the requested phone hardware action",
            )
        }

        val volumeMatch = setMediaVolume.matchEntire(request) ?: return null
        val percent = volumeMatch.groupValues[1]
        return PlanStep(
            index = 0,
            description = "Set the phone media volume to $percent percent",
            tool = "control_phone_hardware",
            args = mapOf("action" to "set_media_volume", "percent" to percent),
            verify = "Android reports the resulting phone media volume",
        )
    }
}

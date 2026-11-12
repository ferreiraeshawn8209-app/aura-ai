package com.aura.ai.agent

/** Routes unambiguous requests for basic, non-unique phone status to the local device tool. */
internal object DeviceStatusCommandRouter {
    private val wakePrefix = Regex("^(?:yo\\s*,?\\s+yo\\s*,?\\s+yo|hey\\s+aura|aura)\\s*[,!:.-]?\\s+", RegexOption.IGNORE_CASE)
    private val politePrefix = Regex("^(?:(?:please|could you|can you|would you)\\s+)+", RegexOption.IGNORE_CASE)
    private val politeSuffix = Regex("\\s+please$", RegexOption.IGNORE_CASE)
    private val statusRequest = Regex(
        "^(?:(?:what(?:'s| is)|check|read|get|show me|tell me)\\s+)?" +
            "(?:(?:my|the)\\s+)?(?:phone\\s+)?" +
            "(?:battery(?:\\s+(?:level|status|percentage|percent|charge))?|device\\s+status|phone\\s+status|phone\\s+model|android\\s+version)" +
            "(?:\\s+(?:at|left))?$",
        RegexOption.IGNORE_CASE,
    )
    private val howMuchBattery = Regex(
        "^how\\s+much\\s+battery(?:\\s+(?:level|charge))?(?:\\s+(?:do i have|is left))?$",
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

        val batteryRequested = Regex("\\bbattery\\b", RegexOption.IGNORE_CASE).containsMatchIn(request)
        if (!statusRequest.matches(request) && !howMuchBattery.matches(request)) return null
        return PlanStep(
            index = 0,
            description = if (batteryRequested) "Read the phone battery level" else "Read basic phone status",
            tool = "device_status",
            args = if (batteryRequested) mapOf("require_battery" to "true") else emptyMap(),
            verify = if (batteryRequested) "Android returns the phone battery percentage" else "Android returns basic non-unique device details",
        )
    }
}

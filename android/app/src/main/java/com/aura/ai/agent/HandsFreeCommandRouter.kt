package com.aura.ai.agent

/** Direct route for explicit requests to start or stop Aura's own wake listener. */
internal object HandsFreeCommandRouter {
    private val handsFreeTarget = Regex(
        "\\b(?:hands?[- ]?free(?:\\s+mode)?|wake[- ]?word(?:\\s+(?:mode|listening|detection))?|wake phrase(?:\\s+detection)?)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val enableRequest = Regex(
        "\\b(?:enable|activate|start|resume|turn\\s+(?:it\\s+)?on|switch\\s+(?:it\\s+)?on)\\b|\\bon\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val disableRequest = Regex(
        "\\b(?:disable|deactivate|stop|pause|turn\\s+(?:it\\s+)?off|switch\\s+(?:it\\s+)?off)\\b|\\boff\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val statusQuestion = Regex(
        "^(?:is|are|was|were|do|does|did|what|why|how|when|where)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun route(text: String): PlanStep? {
        val rawRequest = text.trim()
        if (rawRequest.endsWith('?') && statusQuestion.containsMatchIn(rawRequest)) return null
        val request = rawRequest.trimEnd('.', '!', '?')
        if (!handsFreeTarget.containsMatchIn(request)) return null

        val enabled = when {
            enableRequest.containsMatchIn(request) -> true
            disableRequest.containsMatchIn(request) -> false
            else -> return null
        }

        return PlanStep(
            index = 0,
            description = if (enabled) "Enable Aura hands-free wake listening" else "Disable Aura hands-free wake listening",
            tool = "set_hands_free_mode",
            args = mapOf("enabled" to enabled.toString()),
            verify = if (enabled) "The setting is enabled and Android accepts the foreground listener start request" else "The listener is stopped and the setting is disabled",
        )
    }
}

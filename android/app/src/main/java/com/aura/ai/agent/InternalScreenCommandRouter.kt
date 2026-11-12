package com.aura.ai.agent

/** Maps explicit screen-opening commands to T1000's own destinations. */
object InternalScreenCommandRouter {
    private val commandPattern = Regex(
        "^(?:please\\s+)?(?:open|launch|go\\s+to|take\\s+me\\s+to|switch\\s+to|navigate\\s+to)\\s+(?:the\\s+)?(?:(?:t1000|aura)\\s+)?(.+?)\\s*[.!?]*$",
        RegexOption.IGNORE_CASE,
    )

    private val destinations = mapOf(
        "agent" to AgentScreen.AGENT,
        "chat" to AgentScreen.AGENT,
        "finance" to AgentScreen.FINANCE,
        "finances" to AgentScreen.FINANCE,
        "build" to AgentScreen.BUILD,
        "builder" to AgentScreen.BUILD,
        "app builder" to AgentScreen.BUILD,
        "trading" to AgentScreen.TRADING,
        "trade" to AgentScreen.TRADING,
        "more" to AgentScreen.MORE,
        "browser" to AgentScreen.BROWSER,
        "web browser" to AgentScreen.BROWSER,
        "skills" to AgentScreen.SKILLS,
        "memory" to AgentScreen.MEMORY,
        "settings" to AgentScreen.SETTINGS,
        "app settings" to AgentScreen.SETTINGS,
        "creations" to AgentScreen.CREATIONS,
        "images and video" to AgentScreen.CREATIONS,
        "music" to AgentScreen.MUSIC_LIBRARY,
        "music library" to AgentScreen.MUSIC_LIBRARY,
        "assistant access" to AgentScreen.ASSISTANT_ACCESS,
        "permissions" to AgentScreen.ASSISTANT_ACCESS,
        "dj" to AgentScreen.DJ,
        "virtualdj" to AgentScreen.DJ,
        "virtual dj" to AgentScreen.DJ,
        "research" to AgentScreen.RESEARCH,
        "web research" to AgentScreen.RESEARCH,
    )

    fun route(command: String): AgentScreen? {
        val target = commandPattern.find(command.trim())?.groupValues?.getOrNull(1)
            ?.trim()
            ?.removeSuffix(" screen")
            ?.removeSuffix(" tab")
            ?.trim()
            ?.lowercase()
            ?: return null
        return destinations[target]
    }
}

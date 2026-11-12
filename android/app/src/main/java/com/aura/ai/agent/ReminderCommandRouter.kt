package com.aura.ai.agent

/** Model-free parser for clear relative reminder requests. */
internal object ReminderCommandRouter {
    private val command = Regex(
        "^(?:please\\s+)?(?:(?:remind me|reminder for me)\\s+in|set\\s+(?:a\\s+)?(?:timer|reminder)\\s+for|timer\\s+for)\\s+(\\d+)\\s*(seconds?|secs?|s|minutes?|mins?|m|hours?|hrs?|h|days?|d)\\b(?:\\s+(?:to|about|that)\\s+(.+))?$",
        RegexOption.IGNORE_CASE,
    )

    fun route(text: String): PlanStep? {
        val match = command.matchEntire(text.trim()) ?: return null
        val amount = match.groupValues[1].toLongOrNull() ?: return null
        val unit = match.groupValues[2].lowercase()
        val multiplier = when (unit) {
            "s", "sec", "secs", "second", "seconds" -> 1L
            "m", "min", "mins", "minute", "minutes" -> 60L
            "h", "hr", "hrs", "hour", "hours" -> 3600L
            "d", "day", "days" -> 86400L
            else -> return null
        }
        if (amount > 86400L / multiplier) return null
        val seconds = amount * multiplier
        if (seconds !in 1..86400) return null
        val title = match.groupValues[3].trim().trimEnd('.', '!', '?').ifBlank { "Timer complete" }
        if (title.length > 200) return null
        return PlanStep(
            index = 0,
            description = "Schedule an Aura reminder for $title",
            tool = "set_timer",
            args = mapOf("title" to title, "seconds" to seconds.toString()),
            verify = "Aura queues a local reminder notification for the requested delay",
        )
    }
}

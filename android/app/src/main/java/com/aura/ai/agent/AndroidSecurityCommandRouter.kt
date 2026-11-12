package com.aura.ai.agent

/** Deterministic routing for explicit installed-app security review commands. */
internal object AndroidSecurityCommandRouter {
    private val scanRequest = Regex(
        "^(please\\s+)?(?:scan|check|review|find)\\b.*\\b(?:installed\\s+apps?|apps?|malware|spyware|spy\\s+apps?|viruses?|suspicious\\s+apps?)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val appAction = Regex(
        "^(please\\s+)?(block|disable|remove|uninstall|review|open)\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )

    fun route(text: String): PlanStep? {
        val request = text.trim()
        if (scanRequest.containsMatchIn(request)) {
            return PlanStep(
                0,
                "Review installed Android apps for security risk signals",
                "scan_installed_apps_for_risk_signals",
                emptyMap(),
                "The local installed-app review report is returned with its detection limits stated",
            )
        }

        val match = appAction.matchEntire(request) ?: return null
        val action = match.groupValues[2].lowercase()
        val rawTarget = match.groupValues[3]
            .replace(Regex("^(?:the\\s+)?(?:app\\s+)?", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(?:settings|app\\s+settings|app\\s+info|permissions)\\s+(?:for|of)\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
            .trimEnd('.', ',', '!')
        val appName = when {
            action == "open" && Regex("^(?:settings|app\\s+settings|app\\s+info)\\s+(?:for|of)\\s+", RegexOption.IGNORE_CASE).containsMatchIn(match.groupValues[3]) -> rawTarget
            action in setOf("block", "disable", "remove", "uninstall", "review") -> rawTarget
            else -> return null
        }
        if (appName.isBlank() || appName.equals("apps", ignoreCase = true)) return null
        return PlanStep(
            0,
            "Open Android App Info so the user can review $appName",
            "open_app_settings_for_review",
            mapOf("app_name" to appName),
            "Android opens App Info for the uniquely matched installed app; the user decides whether to disable or uninstall it",
        )
    }
}

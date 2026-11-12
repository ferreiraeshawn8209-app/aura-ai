package com.aura.ai.agent

/** Routes clear GitHub Actions build, deploy, and test requests without relying on a selected model. */
internal object GitHubWorkflowCommandRouter {
    private val command = Regex(
        "^(please\\s+)?(?:(?:run|start|trigger)\\s+)?(build|deploy|test)(?:\\s+(?:and|&)\\s+(build|deploy|test))*\\b.*$",
        RegexOption.IGNORE_CASE,
    )
    private val branch = Regex("\\b(?:on|from)\\s+(?:branch\\s+)?([A-Za-z0-9._/-]+)\\s*$", RegexOption.IGNORE_CASE)

    fun route(text: String): PlanStep? {
        val request = text.trim().trimEnd('.', '!', '?')
        if (!Regex("\\b(github|repo|repository|actions|workflow|project)\\b", RegexOption.IGNORE_CASE).containsMatchIn(request)) return null
        if (Regex("\\b(create|make|generate|build)\\b", RegexOption.IGNORE_CASE).containsMatchIn(request) &&
            Regex("\\b(app|application|website|web\\s+app|tracker|tool)\\b", RegexOption.IGNORE_CASE).containsMatchIn(request) &&
            Regex("\\b(add|publish|upload|push)\\b", RegexOption.IGNORE_CASE).containsMatchIn(request)
        ) return null

        val match = command.matchEntire(request) ?: return null
        val intents = Regex("\\b(build|deploy|test)\\b", RegexOption.IGNORE_CASE)
            .findAll(match.groupValues[0])
            .map { it.value.lowercase() }
            .distinct()
            .joinToString(",")
        if (intents.isBlank()) return null

        val branchName = branch.find(request)?.groupValues?.get(1)
        return PlanStep(
            index = 0,
            description = "Start the GitHub Actions $intents workflow${branchName?.let { " on $it" }.orEmpty()}",
            tool = "github_run_project_workflow",
            args = buildMap {
                put("intent", intents)
                if (branchName != null) put("branch", branchName)
            },
            verify = "GitHub reports the workflow was queued; check its run before reporting build or deployment success",
        )
    }
}

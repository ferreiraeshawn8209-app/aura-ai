package com.aura.ai.agent

/** Routes an explicit exact-PR merge request; it never guesses a PR number or repository. */
internal object GitHubMergeCommandRouter {
    private val mergeCommand = Regex(
        "^(please\\s+)?merge\\s+(?:pull\\s+request|pr)\\b(?:\\s+#?(\\d+))?(?:\\s+(?:in|from)\\s+(.+))?$",
        RegexOption.IGNORE_CASE,
    )
    private val githubUrl = Regex("^(?:https?://)?github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)(?:\\.git)?(?:/pull/(\\d+))?/?$", RegexOption.IGNORE_CASE)
    private val ownerRepo = Regex("^([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)$")

    fun route(text: String): PlanStep? {
        val request = text.trim().trimEnd('.', '!', '?')
        val match = mergeCommand.matchEntire(request) ?: return null
        val pullNumber = match.groupValues[2].toIntOrNull()?.takeIf { it > 0 }
        if (pullNumber == null) {
            return PlanStep(
                index = 0,
                description = "Ask the user for the exact pull request number to merge",
                verify = "The user supplies a specific open pull request number",
            )
        }

        val repoReference = match.groupValues[3].trim().takeIf(String::isNotBlank)
        val parsedRepository = repoReference?.let(::parseRepositoryReference)
        if (repoReference != null && parsedRepository == null) {
            return PlanStep(
                index = 0,
                description = "Ask the user for the exact GitHub repository in owner/repository format",
                verify = "The user supplies a specific GitHub repository",
            )
        }
        if (parsedRepository?.pullNumber != null && parsedRepository.pullNumber != pullNumber) {
            return PlanStep(
                index = 0,
                description = "Ask the user to resolve the mismatch between pull request #$pullNumber and the GitHub URL",
                verify = "The exact pull request number is unambiguous",
            )
        }

        val args = buildMap {
            put("pull_number", pullNumber.toString())
            parsedRepository?.let {
                put("owner", it.owner)
                put("repo", it.repo)
            }
        }
        return PlanStep(
            index = 0,
            description = "Merge GitHub pull request #$pullNumber",
            tool = "github_merge_pull_request",
            args = args,
            verify = "GitHub confirms the exact pull request is open and mergeable and reports the merge result",
        )
    }

    private fun parseRepositoryReference(value: String): RepositoryReference? {
        val urlMatch = githubUrl.matchEntire(value)
        if (urlMatch != null) {
            return RepositoryReference(
                owner = urlMatch.groupValues[1],
                repo = urlMatch.groupValues[2],
                pullNumber = urlMatch.groupValues[3].toIntOrNull(),
            )
        }
        return ownerRepo.matchEntire(value)?.let { match ->
            RepositoryReference(match.groupValues[1], match.groupValues[2], null)
        }
    }

    private data class RepositoryReference(val owner: String, val repo: String, val pullNumber: Int?)
}

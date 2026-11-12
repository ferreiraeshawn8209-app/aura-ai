package com.aura.ai.agent

/** Routes clear branch comparisons to GitHub without asking a model to infer ref names. */
internal object GitHubCompareCommandRouter {
    private val wordForm = Regex(
        "^(please\\s+)?(?:compare|diff)\\s+(?:branch\\s+|ref\\s+)?(.+?)\\s+(?:to|against|with|and)\\s+(?:branch\\s+|ref\\s+)?(.+)$",
        RegexOption.IGNORE_CASE,
    )
    private val rangeForm = Regex("^(please\\s+)?diff\\s+(.+?)\\.\\.\\.(.+)$", RegexOption.IGNORE_CASE)

    fun route(text: String): PlanStep? {
        val request = text.trim().trimEnd('.', '!', '?')
        val match = wordForm.matchEntire(request) ?: rangeForm.matchEntire(request) ?: return null
        val base = match.groupValues[2].trim().trim('`', '\'', '"')
        val head = match.groupValues[3].trim().trim('`', '\'', '"')
        if (base.isBlank() || head.isBlank() || base.equals("branch", true) || base.equals("ref", true) || head.equals("branch", true) || head.equals("ref", true) ||
            base.any(Char::isWhitespace) || head.any(Char::isWhitespace) || base.length > 255 || head.length > 255
        ) return null
        return PlanStep(
            index = 0,
            description = "Compare GitHub refs $base and $head",
            tool = "github_compare_refs",
            args = mapOf("base" to base, "head" to head),
            verify = "GitHub returns the comparison status and a bounded list of changed files and patches",
        )
    }
}

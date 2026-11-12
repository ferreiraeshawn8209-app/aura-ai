package com.aura.ai.research

/** Shared caps keep default goals seedable and ensure every active goal gets its daily run. */
internal object ResearchLimits {
    const val MAX_SAVED_GOALS = 20
    const val MAX_ACTIVE_GOALS = 5
    const val MAX_DAILY_RUNS = MAX_ACTIVE_GOALS
}

/** The user's requested daily SEO target, also shown as the editable Research suggestion. */
internal object DefaultWebsiteSeoGoal {
    const val WEBSITE_URL = "https://beatkulture.co.za"
    const val SEARCH_PHRASE = "DJ hire in Pretoria"
    const val MAX_SAVED_GOALS = ResearchLimits.MAX_SAVED_GOALS
    const val MAX_ACTIVE_GOALS = ResearchLimits.MAX_ACTIVE_GOALS

    fun topic(): String = requireNotNull(WebsiteSeoGoalPolicy.createTopic(WEBSITE_URL, SEARCH_PHRASE))

    fun matches(topic: String): Boolean =
        WebsiteSeoGoalPolicy.parseTopic(topic)?.host == "beatkulture.co.za"
}

internal object DefaultResearchGoalBootstrapPolicy {
    fun shouldCreate(
        setupCompleted: Boolean,
        matchingGoalExists: Boolean,
        savedGoalCount: Int,
        activeGoalCount: Int,
    ): Boolean =
        !setupCompleted &&
            !matchingGoalExists &&
            savedGoalCount < DefaultWebsiteSeoGoal.MAX_SAVED_GOALS &&
            activeGoalCount < DefaultWebsiteSeoGoal.MAX_ACTIVE_GOALS
}

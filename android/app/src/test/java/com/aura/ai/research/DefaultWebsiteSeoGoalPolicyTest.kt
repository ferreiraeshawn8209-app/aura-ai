package com.aura.ai.research

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultWebsiteSeoGoalPolicyTest {
    @Test
    fun defaultTopicUsesTheRequestedBusinessSiteAndSearchPhrase() {
        val topic = DefaultWebsiteSeoGoal.topic()
        val parsed = WebsiteSeoGoalPolicy.parseTopic(topic)

        assertNotNull(parsed)
        assertEquals("beatkulture.co.za", parsed?.host)
        assertEquals("DJ hire in Pretoria", parsed?.searchPhrase)
        assertTrue(DefaultWebsiteSeoGoal.matches(topic))
        assertFalse(DefaultWebsiteSeoGoal.matches("Android offline speech recognition"))
    }

    @Test
    fun bootstrapCreatesOnlyOnceWhenThereIsRoom() {
        assertTrue(
            DefaultResearchGoalBootstrapPolicy.shouldCreate(
                setupCompleted = false,
                matchingGoalExists = false,
                savedGoalCount = 0,
                activeGoalCount = 0,
            ),
        )
    }

    @Test
    fun bootstrapDoesNotDuplicateCompletedOrExistingGoals() {
        assertFalse(shouldCreate(setupCompleted = true))
        assertFalse(shouldCreate(matchingGoalExists = true))
    }

    @Test
    fun bootstrapRespectsResearchGoalLimitsAndRetriesWhenAtCapacity() {
        assertFalse(shouldCreate(savedGoalCount = DefaultWebsiteSeoGoal.MAX_SAVED_GOALS))
        assertFalse(shouldCreate(activeGoalCount = DefaultWebsiteSeoGoal.MAX_ACTIVE_GOALS))
        assertTrue(shouldCreate(savedGoalCount = DefaultWebsiteSeoGoal.MAX_SAVED_GOALS - 1))
        assertTrue(shouldCreate(activeGoalCount = DefaultWebsiteSeoGoal.MAX_ACTIVE_GOALS - 1))
    }

    @Test
    fun reservesRoomForBothDefaultDailyGoalsAlongsideThreeExistingTopics() {
        assertEquals(5, ResearchLimits.MAX_ACTIVE_GOALS)
        assertEquals(ResearchLimits.MAX_ACTIVE_GOALS, ResearchLimits.MAX_DAILY_RUNS)
        assertTrue(shouldCreate(savedGoalCount = 3, activeGoalCount = 3))
        assertFalse(shouldCreate(savedGoalCount = 5, activeGoalCount = 5))
    }

    private fun shouldCreate(
        setupCompleted: Boolean = false,
        matchingGoalExists: Boolean = false,
        savedGoalCount: Int = 0,
        activeGoalCount: Int = 0,
    ): Boolean = DefaultResearchGoalBootstrapPolicy.shouldCreate(
        setupCompleted = setupCompleted,
        matchingGoalExists = matchingGoalExists,
        savedGoalCount = savedGoalCount,
        activeGoalCount = activeGoalCount,
    )
}

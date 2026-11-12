package com.aura.ai.research

import android.content.Context
import androidx.core.content.edit
import com.aura.ai.data.local.dao.ResearchDao
import com.aura.ai.data.local.entity.ResearchGoalEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Seeds the requested daily SEO and evidence-based longevity reviews after unlock. */
@Singleton
class DefaultDailyResearchGoalsBootstrapper @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: ResearchDao,
    private val scheduler: ResearchScheduler,
) {
    private val mutex = Mutex()

    suspend fun ensureSeeded() = mutex.withLock {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        var goals = dao.observeGoals().first()
        val plans = listOf(
            SetupPlan(
                topic = DefaultWebsiteSeoGoal.topic(),
                preferenceKey = KEY_SEO_SETUP_COMPLETED,
                matches = DefaultWebsiteSeoGoal::matches,
            ),
            SetupPlan(
                topic = DefaultLongevityResearchGoal.TOPIC,
                preferenceKey = KEY_LONGEVITY_SETUP_COMPLETED,
                matches = DefaultLongevityResearchGoal::matches,
            ),
        )

        plans.forEach { plan ->
            val setupCompleted = preferences.getBoolean(plan.preferenceKey, false)
            val existingGoal = goals.firstOrNull { plan.matches(it.topic) }
            if (existingGoal != null) {
                if (existingGoal.enabled) {
                    scheduler.syncSchedule()
                    if (existingGoal.lastRunAt == null) scheduler.runNow(existingGoal.id)
                }
                if (!setupCompleted) preferences.edit { putBoolean(plan.preferenceKey, true) }
                return@forEach
            }

            if (!DefaultResearchGoalBootstrapPolicy.shouldCreate(
                    setupCompleted = setupCompleted,
                    matchingGoalExists = false,
                    savedGoalCount = goals.size,
                    activeGoalCount = goals.count { it.enabled },
                )
            ) return@forEach

            val goalId = dao.insertGoal(ResearchGoalEntity(topic = plan.topic))
            goals = goals + ResearchGoalEntity(id = goalId, topic = plan.topic)
            scheduler.syncSchedule()
            scheduler.runNow(goalId)
            preferences.edit { putBoolean(plan.preferenceKey, true) }
        }
    }

    private data class SetupPlan(
        val topic: String,
        val preferenceKey: String,
        val matches: (String) -> Boolean,
    )

    private companion object {
        const val PREFERENCES_NAME = "aura_daily_seo_setup"
        const val KEY_SEO_SETUP_COMPLETED = "beatkulture_daily_goal_seeded"
        const val KEY_LONGEVITY_SETUP_COMPLETED = "longevity_daily_goal_seeded"
    }
}

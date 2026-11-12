package com.aura.ai.ui.research

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aura.ai.data.local.dao.ResearchDao
import com.aura.ai.data.local.entity.ResearchGoalEntity
import com.aura.ai.data.local.entity.ResearchReportEntity
import com.aura.ai.research.ResearchLimits
import com.aura.ai.research.ResearchScheduler
import com.aura.ai.research.WebsiteSeoGoalPolicy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ResearchViewModel @Inject constructor(
    private val dao: ResearchDao,
    private val scheduler: ResearchScheduler,
) : ViewModel() {
    val goals: StateFlow<List<ResearchGoalEntity>> =
        dao.observeGoals().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val reports: StateFlow<List<ResearchReportEntity>> =
        dao.observeReports().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init { viewModelScope.launch { runCatching { scheduler.syncSchedule() } } }

    fun addGoal(topic: String) {
        val cleanTopic = topic.trim().take(160)
        if (cleanTopic.length < 3) return
        insertGoal(cleanTopic)
    }

    fun addWebsiteSeoGoal(websiteUrl: String, searchPhrase: String) {
        val topic = WebsiteSeoGoalPolicy.createTopic(websiteUrl, searchPhrase) ?: return
        insertGoal(topic)
    }

    private fun insertGoal(topic: String) {
        viewModelScope.launch {
            if (dao.goalCount() >= MAX_GOALS || dao.enabledGoalCount() >= MAX_ACTIVE_GOALS) return@launch
            val goalId = dao.insertGoal(ResearchGoalEntity(topic = topic))
            scheduler.syncSchedule()
            scheduler.runNow(goalId)
        }
    }

    fun runNow(id: Long) { scheduler.runNow(id) }

    fun approveReport(id: Long) {
        viewModelScope.launch { dao.approveReport(id) }
    }

    fun setEnabled(goal: ResearchGoalEntity, enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && !goal.enabled && dao.enabledGoalCount() >= MAX_ACTIVE_GOALS) return@launch
            dao.updateGoal(goal.copy(enabled = enabled))
            scheduler.syncSchedule()
        }
    }

    fun deleteGoal(id: Long) {
        viewModelScope.launch {
            dao.deleteGoal(id)
            scheduler.syncSchedule()
        }
    }

    companion object {
        const val MAX_GOALS = ResearchLimits.MAX_SAVED_GOALS
        const val MAX_ACTIVE_GOALS = ResearchLimits.MAX_ACTIVE_GOALS
    }
}

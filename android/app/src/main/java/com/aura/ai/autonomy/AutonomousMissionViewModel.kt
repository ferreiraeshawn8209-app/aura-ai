package com.aura.ai.autonomy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AutonomousMissionViewModel @Inject constructor(
    private val repository: AutonomousMissionRepository,
) : ViewModel() {
    val dashboard: StateFlow<AutonomousMissionDashboard?> = repository.dashboard
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch { repository.ensureInitialized() }
    }

    fun setPursueGoal(enabled: Boolean) {
        viewModelScope.launch { repository.setPursueGoal(enabled) }
    }

    fun approveObjective(id: Long) {
        viewModelScope.launch { repository.approveObjective(id) }
    }

    /** Owner override: run a blocked self-development commit again instead of its failed run. */
    fun retryWithFreshVerification(id: Long) {
        viewModelScope.launch { repository.retryWithFreshVerification(id) }
    }

    fun setSelfDevelopmentRepository(repository: String) {
        viewModelScope.launch { this@AutonomousMissionViewModel.repository.setSelfDevelopmentRepository(repository) }
    }

    fun markCurrentObjectiveReviewed() {
        viewModelScope.launch { repository.markActiveObjectiveReviewed() }
    }
}

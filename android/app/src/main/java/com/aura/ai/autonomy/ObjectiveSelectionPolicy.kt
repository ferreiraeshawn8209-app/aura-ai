package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.AutonomousObjectiveEntity
import com.aura.ai.data.local.entity.ObjectivePriority
import com.aura.ai.data.local.entity.ObjectiveStatus

/** One tested selector for the existing task queue. NORMAL tasks are runnable, not silently skipped. */
internal object ObjectiveSelectionPolicy {
    fun selectNext(objectives: List<AutonomousObjectiveEntity>): AutonomousObjectiveEntity? =
        objectives.asSequence()
            .filter { it.status == ObjectiveStatus.QUEUED.name && !it.requiresOwnerApproval }
            .sortedWith(
                compareByDescending<AutonomousObjectiveEntity> { priorityRank(it.priority) }
                    .thenBy { it.createdAt }
                    .thenBy { it.id },
            )
            .firstOrNull()

    private fun priorityRank(priority: String): Int = when (priority) {
        ObjectivePriority.CRITICAL.name -> 4
        ObjectivePriority.HIGH.name -> 3
        ObjectivePriority.NORMAL.name -> 2
        else -> 1
    }
}

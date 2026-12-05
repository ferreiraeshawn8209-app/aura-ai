package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.AutonomousObjectiveEntity
import com.aura.ai.data.local.entity.ObjectivePriority
import com.aura.ai.data.local.entity.ObjectiveStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObjectiveSelectionPolicyTest {
    @Test
    fun normalPriorityObjectiveIsEligibleWhenNoHigherPrioritySafeWorkExists() {
        val normal = objective(id = 2, priority = ObjectivePriority.NORMAL.name)

        assertEquals(normal.id, ObjectiveSelectionPolicy.selectNext(listOf(normal))?.id)
    }

    @Test
    fun highPriorityRunsBeforeNormalAndLowObjectives() {
        val next = ObjectiveSelectionPolicy.selectNext(
            listOf(
                objective(id = 1, priority = ObjectivePriority.LOW.name),
                objective(id = 2, priority = ObjectivePriority.NORMAL.name),
                objective(id = 3, priority = ObjectivePriority.HIGH.name),
            ),
        )

        assertEquals(3L, next?.id)
    }

    @Test
    fun approvalOnlyAndNonQueuedObjectivesAreNotAutomaticallySelected() {
        assertNull(
            ObjectiveSelectionPolicy.selectNext(
                listOf(
                    objective(id = 1, priority = ObjectivePriority.CRITICAL.name, approval = true),
                    objective(id = 2, priority = ObjectivePriority.HIGH.name, status = ObjectiveStatus.COMPLETED.name),
                ),
            ),
        )
    }

    private fun objective(
        id: Long,
        priority: String,
        approval: Boolean = false,
        status: String = ObjectiveStatus.QUEUED.name,
    ) = AutonomousObjectiveEntity(
        id = id,
        title = "Objective $id",
        category = "RESEARCH",
        priority = priority,
        status = status,
        requiresOwnerApproval = approval,
        sourceKey = "test-$id",
        createdAt = id,
    )
}

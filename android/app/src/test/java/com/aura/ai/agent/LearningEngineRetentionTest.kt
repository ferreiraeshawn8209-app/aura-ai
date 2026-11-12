package com.aura.ai.agent

import com.aura.ai.data.local.dao.TaskHistoryDao
import com.aura.ai.data.local.entity.TaskHistoryEntity
import com.aura.ai.data.local.entity.TaskOutcome
import com.aura.ai.data.repository.SkillRepository
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class LearningEngineRetentionTest {
    @Test
    fun removesTaskRecordsOlderThanThirtyDaysBeforeSavingANewRun() = runTest {
        val history = mock<TaskHistoryDao>()
        whenever(history.insert(any())).thenReturn(1L)
        val engine = LearningEngine(mock<SkillRepository>(), history, Json)

        engine.recordRun(
            request = "Read recent email",
            plan = Plan(emptyList()),
            transcript = "Sensitive message body",
            outcome = TaskOutcome.SUCCESS,
            startedAt = System.currentTimeMillis(),
            skillId = null,
        )

        val cutoff = argumentCaptor<Long>()
        verify(history).deleteFinishedBefore(cutoff.capture())
        val entry = argumentCaptor<TaskHistoryEntity>()
        verify(history).insert(entry.capture())
        assertEquals(entry.firstValue.finishedAt - THIRTY_DAYS_MILLIS, cutoff.firstValue)
        assertEquals("Sensitive message body", entry.firstValue.outcomeJson)
    }

    private companion object {
        const val THIRTY_DAYS_MILLIS = 30L * 24 * 60 * 60 * 1000
    }
}

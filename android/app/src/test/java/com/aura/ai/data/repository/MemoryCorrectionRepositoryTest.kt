package com.aura.ai.data.repository

import com.aura.ai.data.local.dao.MemoryDao
import com.aura.ai.data.local.entity.MemoryEntity
import com.aura.ai.data.local.entity.MemoryProvenance
import com.aura.ai.data.local.entity.MemoryStatus
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnitRunner
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(MockitoJUnitRunner::class)
class MemoryCorrectionRepositoryTest {
    @Mock
    private lateinit var dao: MemoryDao

    private lateinit var repository: MemoryRepository

    @Before
    fun setup() {
        repository = MemoryRepository(dao)
    }

    private fun memory(
        id: Long,
        content: String,
        status: MemoryStatus = MemoryStatus.ACTIVE,
        confidence: Int = 80,
        importance: Int = 7,
    ) = MemoryEntity(
        id = id,
        type = "PREFERENCE",
        content = content,
        importance = importance,
        confidence = confidence,
        status = status.name,
    )

    @Test
    fun aCorrectionSavesAConfirmedStatementAndRetiresTheOldOne() = runTest {
        val old = memory(4, "Prefers coffee")
        whenever(dao.getActiveMemories(any())).thenReturn(listOf(old))
        whenever(dao.insertMemory(any())).thenReturn(9L)
        whenever(dao.supersede(any(), any(), any())).thenReturn(1)

        val result = repository.applyCorrection("Prefers tea")

        assertEquals(old, result.previous)
        assertEquals(9L, result.newId)
        verify(dao).supersede(eq(4L), eq(9L), any())
        val saved = argumentCaptor<MemoryEntity>()
        verify(dao).insertMemory(saved.capture())
        assertEquals("Prefers tea", saved.firstValue.content)
        assertEquals(MemoryProvenance.USER_CONFIRMED.name, saved.firstValue.provenance)
        assertEquals(MemoryStatus.ACTIVE.name, saved.firstValue.status)
        assertEquals(95, saved.firstValue.confidence)
    }

    @Test
    fun aCorrectionWithNothingSimilarOnlySavesTheNewStatement() = runTest {
        whenever(dao.getActiveMemories(any())).thenReturn(emptyList())
        whenever(dao.insertMemory(any())).thenReturn(11L)

        val result = repository.applyCorrection("Prefers tea")

        assertNull(result.previous)
        verify(dao, never()).supersede(any(), any(), any())
    }

    @Test
    fun recallOnlyReturnsActiveMemoriesAndMarksThemUsed() = runTest {
        val active = memory(1, "Prefers coffee")
        val retired = memory(2, "Prefers coffee", status = MemoryStatus.SUPERSEDED)
        whenever(dao.getActiveMemories(any())).thenReturn(listOf(active, retired))

        val recalled = repository.recallRelevant("what coffee do I like", limit = 4)

        assertEquals(listOf(1L), recalled.map { it.id })
        verify(dao).markUsed(eq(listOf(1L)), any())
    }

    @Test
    fun recallDoesNotWriteUsageWhenNothingIsSaved() = runTest {
        whenever(dao.getActiveMemories(any())).thenReturn(emptyList())

        val recalled = repository.recallRelevant("anything")

        assertTrue(recalled.isEmpty())
        verify(dao, never()).markUsed(any(), any())
    }

    @Test
    fun consolidationRetiresTheDuplicateAndTheExpiredMemory() = runTest {
        val trusted = memory(1, "The owner prefers coffee", confidence = 90)
        val duplicate = memory(2, "Owner prefers coffee", confidence = 60)
        val expired = MemoryEntity(
            id = 3,
            type = "FACT",
            content = "The owner uses a Pixel phone",
            importance = 6,
            expiresAt = 1L,
        )
        whenever(dao.getActiveMemories(any())).thenReturn(listOf(trusted, duplicate, expired))
        whenever(dao.supersede(any(), any(), any())).thenReturn(1)
        whenever(dao.updateStatus(any(), any(), any())).thenReturn(1)

        val result = repository.consolidate(now = 1_000L)

        assertEquals(1, result.superseded)
        assertEquals(1, result.markedOutdated)
        verify(dao).supersede(eq(2L), eq(1L), eq(1_000L))
        verify(dao).updateStatus(eq(3L), eq(MemoryStatus.OUTDATED.name), eq(1_000L))
    }
}

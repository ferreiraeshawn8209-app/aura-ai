package com.aura.ai.data.repository

import com.aura.ai.data.local.dao.MemoryDao
import com.aura.ai.data.local.entity.MemoryCategory
import com.aura.ai.data.local.entity.MemoryEntity
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnitRunner
import org.mockito.Mockito.verify
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import kotlin.test.assertEquals

@RunWith(MockitoJUnitRunner::class)
class MemoryRepositoryTest {
    @Mock
    private lateinit var mockMemoryDao: MemoryDao

    private lateinit var repository: MemoryRepository

    @Before
    fun setup() {
        repository = MemoryRepository(mockMemoryDao)
    }

    @Test
    fun testRememberFact() = runTest {
        whenever(mockMemoryDao.insertMemory(any())).thenReturn(1L)

        val id = repository.rememberFact("PREFERENCE", "User likes coffee", 8)

        assertEquals(1L, id)
        verify(mockMemoryDao).insertMemory(any())
    }

    @Test
    fun rememberPersistsSourceAndCategoryAsMemoryMetadata() = runTest {
        whenever(mockMemoryDao.insertMemory(any())).thenReturn(2L)

        repository.remember("Aura should use concise replies", MemoryCategory.INSTRUCTION, source = "agent")

        val captured = argumentCaptor<MemoryEntity>()
        verify(mockMemoryDao).insertMemory(captured.capture())
        val metadata = Json.parseToJsonElement(captured.firstValue.metadata).jsonObject
        assertEquals("agent", metadata["source"]?.jsonPrimitive?.content)
        assertEquals("INSTRUCTION", metadata["category"]?.jsonPrimitive?.content)
    }

    @Test
    fun testSearchMemories() = runTest {
        val mockMemories = listOf(
            MemoryEntity(id = 1, type = "PREFERENCE", content = "Likes coffee")
        )
        whenever(mockMemoryDao.searchMemories("coffee")).thenReturn(flowOf(mockMemories))

        repository.searchMemories("coffee").collect { memories ->
            assertEquals(1, memories.size)
            assertEquals("Likes coffee", memories[0].content)
        }
    }

    @Test
    fun testGetMemoriesByType() = runTest {
        val mockMemories = listOf(
            MemoryEntity(id = 1, type = "PREFERENCE", content = "Preference 1")
        )
        whenever(mockMemoryDao.getMemoriesByType("PREFERENCE")).thenReturn(flowOf(mockMemories))

        repository.getMemoriesByType("PREFERENCE").collect { memories ->
            assertEquals(1, memories.size)
        }
    }
}

package com.aura.ai.data.repository

import com.aura.ai.data.local.dao.SkillDao
import com.aura.ai.data.local.entity.SkillEntity
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class SkillRepositoryTest {
    @Test
    fun failedRunRevisionIsSavedAsAnInactiveReviewDraft() = runTest {
        val dao = mock<SkillDao>()
        whenever(dao.insertSkill(any())).thenReturn(12L)
        val repository = SkillRepository(dao, Json)
        val parent = skill(id = 4L, status = "STORE")

        val id = repository.evolve(parent, "{\"steps\":[]}")

        val saved = argumentCaptor<SkillEntity>()
        verify(dao).insertSkill(saved.capture())
        assertEquals(12L, id)
        assertEquals("DRAFT", saved.firstValue.status)
        assertTrue(saved.firstValue.name.contains("revision draft"))
        assertTrue(saved.firstValue.instructions.contains("did not pass verification"))
        assertTrue(saved.firstValue.instructions.contains("{\"steps\":[]}"))
    }

    @Test
    fun legacyLearnRevisionCanBeApprovedAfterReview() = runTest {
        val dao = mock<SkillDao>()
        whenever(dao.getSkillById(8L)).thenReturn(skill(id = 8L, status = "LEARN"))
        val repository = SkillRepository(dao, Json)

        assertTrue(repository.approveDraft(8L))

        val updated = argumentCaptor<SkillEntity>()
        verify(dao).updateSkill(updated.capture())
        assertEquals("STORE", updated.firstValue.status)
    }

    private fun skill(id: Long, status: String) = SkillEntity(
        id = id,
        name = "Music organizer",
        description = "Organize music by genre",
        instructions = "steps",
        status = status,
        testCriteria = "[]",
        verificationCriteria = "[]",
    )
}

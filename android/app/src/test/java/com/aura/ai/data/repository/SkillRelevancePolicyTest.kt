package com.aura.ai.data.repository

import com.aura.ai.data.local.entity.SkillEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillRelevancePolicyTest {
    @Test
    fun matchesSimilarMultiWordRequestsAndRanksTitleMatchFirst() {
        val descriptionOnly = skill(
            id = 1,
            name = "Personal workflow",
            description = "Organize music playlists by genre",
        )
        val titleMatch = skill(
            id = 2,
            name = "Music genre organization",
            description = "Sort a music library into genres",
        )

        val ranked = SkillRelevancePolicy.rank("Please organize my music by genres", listOf(descriptionOnly, titleMatch))

        assertEquals(listOf(2L, 1L), ranked.map { it.id })
    }

    @Test
    fun inactiveDraftsNeverMatch() {
        val draft = skill(id = 1, name = "Music genre organization", description = "Sort songs", status = "DRAFT")

        assertTrue(SkillRelevancePolicy.rank("organize music by genre", listOf(draft)).isEmpty())
    }

    @Test
    fun requiresMeaningfulOverlapAndAnApprovedSkillTitleMatch() {
        val unrelated = skill(id = 1, name = "Email clients", description = "Send messages professionally")
        val generic = skill(id = 2, name = "Music library", description = "Keep files organized")

        assertTrue(SkillRelevancePolicy.rank("organize music by genre", listOf(unrelated)).isEmpty())
        assertTrue(SkillRelevancePolicy.rank("please help me organize music by genre", listOf(generic)).isEmpty())
    }

    private fun skill(
        id: Long,
        name: String,
        description: String,
        status: String = "STORE",
    ) = SkillEntity(
        id = id,
        name = name,
        description = description,
        instructions = "[]",
        status = status,
        testCriteria = "[]",
        verificationCriteria = "[]",
    )
}

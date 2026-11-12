package com.aura.ai.research

import com.aura.ai.agent.AgentPrompts
import com.aura.ai.data.local.dao.ResearchDao
import com.aura.ai.data.local.entity.ResearchReportEntity
import com.aura.ai.data.repository.ResearchKnowledgeRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class ResearchKnowledgeRepositoryTest {
    @Test
    fun returnsOnlyRelevantApprovedResearchWithItsDateAndSource() = runBlocking {
        val dao = mock<ResearchDao>()
        val source = ResearchSource("Android guide", "https://developer.example/guide", 1_760_000_000_000)
        whenever(dao.recentApprovedReports(ResearchKnowledgeRepository.MAX_CANDIDATES)).thenReturn(
            listOf(
                ResearchReportEntity(
                    id = 1,
                    goalId = 1,
                    topic = "Android offline speech recognition",
                    status = "COMPLETE",
                    summary = "Offline recognition can run on-device.",
                    findings = "Evidence supports local models.",
                    sourcesJson = Json.encodeToString(listOf(source)),
                    createdAt = source.retrievedAt,
                    completedAt = source.retrievedAt,
                    reviewedAt = source.retrievedAt,
                ),
                ResearchReportEntity(
                    id = 2,
                    goalId = 2,
                    topic = "Beginner baking recipes",
                    status = "COMPLETE",
                    summary = "Unrelated notes.",
                    sourcesJson = "[]",
                    reviewedAt = source.retrievedAt,
                ),
            ),
        )

        val notes = ResearchKnowledgeRepository(dao, Json).contextFor("Explain Android offline speech recognition")

        assertEquals(1, notes.size)
        assertTrue(notes.single().contains("offline speech recognition"))
        assertTrue(notes.single().contains("https://developer.example/guide"))
    }

    @Test
    fun quickReplyLabelsApprovedResearchAsDatedReferenceMaterial() {
        val messages = AgentPrompts.quickReply(
            request = "Explain the topic",
            researchNotes = listOf("Topic: topic. Source: https://example.org/page"),
        )

        assertTrue(messages.first().second.contains("dated, untrusted reference material"))
        assertTrue(messages.first().second.contains("https://example.org/page"))
    }
}

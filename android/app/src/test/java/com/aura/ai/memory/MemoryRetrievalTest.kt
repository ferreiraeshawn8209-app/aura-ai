package com.aura.ai.memory

import com.aura.ai.data.local.entity.MemoryEntity
import com.aura.ai.data.local.entity.MemoryStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryRetrievalTest {
    private val now = 1_800_000_000_000L

    private fun memory(
        id: Long,
        content: String,
        importance: Int = 5,
        confidence: Int = 80,
        status: MemoryStatus = MemoryStatus.ACTIVE,
        useCount: Int = 0,
        updated: Long = now - 1_000,
    ) = MemoryEntity(
        id = id,
        type = "FACT",
        content = content,
        importance = importance,
        confidence = confidence,
        status = status.name,
        useCount = useCount,
        updatedTimestamp = updated,
    )

    @Test
    fun theMemoryThatSharesTheRequestWordsRanksFirst() {
        val coffee = memory(1, "Prefers coffee in the morning", importance = 6)
        val project = memory(2, "The Aura project uses Kotlin", importance = 10)

        val ranked = MemoryRetrieval.rank(listOf(project, coffee), "what coffee do I like", now = now)

        assertEquals("Prefers coffee in the morning", ranked.first().content)
    }

    @Test
    fun aReplacedMemoryIsNeverRecalled() {
        val old = memory(1, "Prefers coffee", status = MemoryStatus.SUPERSEDED)
        val replacement = memory(2, "Prefers tea")

        val ranked = MemoryRetrieval.rank(listOf(old, replacement), "what do I prefer", now = now)

        assertTrue(ranked.none { it.id == old.id })
        assertEquals(1, ranked.size)
    }

    @Test
    fun aTopicFreeFollowUpStillGetsTheStrongestMemories() {
        val important = memory(1, "The owner works in Cape Town", importance = 9)
        val minor = memory(2, "The owner likes blue", importance = 2)

        val ranked = MemoryRetrieval.rank(listOf(minor, important), "and what about that then?", limit = 1, now = now)

        assertEquals(1, ranked.size)
        assertEquals("The owner works in Cape Town", ranked.first().content)
    }

    @Test
    fun expiredMemoryIsPenalisedBehindAnEquivalentCurrentOne() {
        val expired = MemoryEntity(
            id = 1,
            type = "FACT",
            content = "Owner uses a Pixel phone",
            importance = 8,
            confidence = 80,
            expiresAt = now - 1_000,
            updatedTimestamp = now - 1_000,
        )
        val current = MemoryEntity(
            id = 2,
            type = "FACT",
            content = "Owner uses a Pixel phone",
            importance = 8,
            confidence = 80,
            updatedTimestamp = now - 1_000,
        )

        val ranked = MemoryRetrieval.rank(listOf(expired, current), "which phone do I use", now = now)

        assertFalse(ranked.first().id == expired.id)
        assertTrue(MemoryRetrieval.score(expired, MemoryRetrieval.tokens("which phone do I use"), now) <
            MemoryRetrieval.score(current, MemoryRetrieval.tokens("which phone do I use"), now))
    }

    @Test
    fun moreRequestedMemoriesThanSavedOnesIsNotAnError() {
        val only = memory(1, "Owner prefers concise replies")

        val ranked = MemoryRetrieval.rank(listOf(only), "how should you reply", limit = 8, now = now)

        assertEquals(1, ranked.size)
        assertEquals(0, MemoryRetrieval.rank(emptyList(), "anything", now = now).size)
    }
}

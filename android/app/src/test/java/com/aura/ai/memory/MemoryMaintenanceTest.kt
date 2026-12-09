package com.aura.ai.memory

import com.aura.ai.data.local.entity.MemoryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryMaintenanceTest {
    private val now = 1_800_000_000_000L

    private fun memory(
        id: Long,
        content: String,
        importance: Int = 5,
        confidence: Int = 80,
        updated: Long = now - 1_000,
    ) = MemoryEntity(
        id = id,
        type = "PREFERENCE",
        content = content,
        importance = importance,
        confidence = confidence,
        updatedTimestamp = updated,
    )

    @Test
    fun nearIdenticalMemoriesAreDuplicatesAndTheWeakerOneIsRetired() {
        val trusted = memory(1, "The owner prefers coffee", confidence = 90)
        val duplicate = memory(2, "Owner prefers coffee", confidence = 70, importance = 9)

        assertTrue(MemoryMaintenance.isDuplicate(trusted, duplicate))
        val losers = MemoryMaintenance.duplicateLosers(listOf(trusted, duplicate), now)
        assertEquals(listOf(2L), losers.map { it.id })
    }

    @Test
    fun aNegatedStatementAboutTheSameSubjectIsAConflict() {
        val positive = memory(1, "The owner uses GitHub")
        val negative = memory(2, "The owner does not use GitHub")

        assertNotNull(MemoryMaintenance.conflict(positive, negative))
    }

    @Test
    fun twoDifferentNumbersForTheSameSubjectAreAConflict() {
        val first = memory(1, "The owner wakes at 5am")
        val second = memory(2, "The owner wakes at 7am")

        assertNotNull(MemoryMaintenance.conflict(first, second))
    }

    @Test
    fun unrelatedMemoriesAreNotAConflict() {
        assertNull(
            MemoryMaintenance.conflict(
                memory(1, "The owner prefers coffee"),
                memory(2, "The owner lives in Cape Town"),
            ),
        )
    }

    @Test
    fun aCorrectionFindsTheStatementItReplaces() {
        val old = memory(1, "Prefers coffee")

        val target = MemoryMaintenance.correctionTarget("Prefers tea", listOf(old), now)

        assertEquals(1L, target?.id)
    }

    @Test
    fun anUnrelatedCorrectionDoesNotReplaceAnything() {
        val unrelated = memory(1, "The owner lives in Cape Town")

        assertNull(MemoryMaintenance.correctionTarget("Prefers tea", listOf(unrelated), now))
    }
}

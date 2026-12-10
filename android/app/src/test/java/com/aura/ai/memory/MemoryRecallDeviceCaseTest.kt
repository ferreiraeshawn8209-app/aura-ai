package com.aura.ai.memory

import com.aura.ai.data.local.entity.MemoryEntity
import com.aura.ai.data.local.entity.MemoryStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reproduces the five-memory case that failed on the Honor CRT-NX1 on 2026-12-09.
 *
 * On the device, "How do I take my coffee?" answered correctly but every active memory was
 * returned and marked used, so the car and office memories rose in rank for later questions.
 * These tests fix the expectation: only memories that answer the request come back.
 */
class MemoryRecallDeviceCaseTest {
    private val now = 1_796_815_384_982L

    private fun memory(
        id: Long,
        content: String,
        importance: Int = 5,
        confidence: Int = 80,
        status: MemoryStatus = MemoryStatus.ACTIVE,
        useCount: Int = 0,
    ) = MemoryEntity(
        id = id,
        type = "FACT",
        content = content,
        importance = importance,
        confidence = confidence,
        status = status.name,
        useCount = useCount,
        updatedTimestamp = now - 60_000,
    )

    /** The exact rows that were on the phone when test C ran. */
    private fun deviceMemories() = listOf(
        memory(1, "Completed: Learn how to create an app that bypasses AI music detectors", importance = 4),
        memory(2, "I take my coffee black with no sugar", importance = 8),
        memory(3, "my sister is called Maria", status = MemoryStatus.SUPERSEDED),
        memory(4, "my sister is called Ana", confidence = 95),
        memory(5, "my car is a blue Toyota", importance = 5),
        memory(6, "my office is on the third floor", importance = 5),
    )

    @Test
    fun theCoffeeQuestionReturnsOnlyTheCoffeeMemory() {
        val ranked = MemoryRetrieval.rank(deviceMemories(), "How do I take my coffee?", now = now)

        assertEquals(listOf(2L), ranked.map { it.id })
    }

    @Test
    fun theSisterQuestionReturnsOnlyTheCurrentSisterMemory() {
        val ranked = MemoryRetrieval.rank(deviceMemories(), "What is my sister called?", now = now)

        assertEquals(listOf(4L), ranked.map { it.id })
    }

    @Test
    fun theCarQuestionDoesNotDragInTheCoffeeOrOfficeMemories() {
        val ranked = MemoryRetrieval.rank(deviceMemories(), "What colour is my car?", now = now)

        assertEquals(listOf(5L), ranked.map { it.id })
    }

    @Test
    fun unusedRecallSlotsAreLeftEmptyInsteadOfBeingFilledWithUnrelatedMemories() {
        val ranked = MemoryRetrieval.rank(deviceMemories(), "How do I take my coffee?", limit = 8, now = now)

        assertTrue("a filler memory was returned: ${ranked.map { it.content }}", ranked.size == 1)
    }

    @Test
    fun oneSharedWordInALongRequestDoesNotClearTheThreshold() {
        val coffee = memory(2, "I take my coffee black with no sugar")
        val car = memory(5, "my car is a blue Toyota")
        // Five content words: car, toyota, office, floor, coffee. The coffee memory answers one of
        // them (20%), which is a coincidence rather than context.
        val ranked = MemoryRetrieval.rank(
            listOf(coffee, car),
            "car toyota office floor coffee",
            now = now,
        )

        assertEquals(listOf(5L), ranked.map { it.id })
    }

    @Test
    fun anOrdinaryTopicFreeFollowUpStillGetsTheStrongestMemory() {
        val ranked = MemoryRetrieval.rank(deviceMemories(), "and what about that?", limit = 1, now = now)

        assertTrue("a follow-up with no topic words should still get context", ranked.isNotEmpty())
    }
}

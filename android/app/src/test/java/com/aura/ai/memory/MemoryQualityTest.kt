package com.aura.ai.memory

import com.aura.ai.data.local.entity.MemoryEntity
import com.aura.ai.data.local.entity.MemoryProvenance
import com.aura.ai.data.local.entity.MemoryStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryQualityTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun memory(
        content: String = "Prefers coffee",
        provenance: MemoryProvenance = MemoryProvenance.USER_STATED,
        confidence: Int = provenance.baseConfidence,
        updated: Long = now,
        status: MemoryStatus = MemoryStatus.ACTIVE,
        expiresAt: Long? = null,
    ) = MemoryEntity(
        id = 1,
        type = "PREFERENCE",
        content = content,
        importance = 8,
        updatedTimestamp = updated,
        provenance = provenance.name,
        confidence = confidence,
        status = status.name,
        expiresAt = expiresAt,
    )

    @Test
    fun anOwnerStatementKeepsItsConfidence() {
        val saved = memory(provenance = MemoryProvenance.USER_STATED, updated = now - 90 * day)

        assertEquals(80, MemoryQuality.effectiveConfidence(saved, now))
        assertFalse(MemoryQuality.isUncertain(saved, now))
    }

    @Test
    fun anUnconfirmedInferenceLosesConfidenceWithAge() {
        val fresh = memory(provenance = MemoryProvenance.AGENT_INFERRED, updated = now)
        val old = memory(provenance = MemoryProvenance.AGENT_INFERRED, updated = now - 28 * day)

        assertEquals(45, MemoryQuality.effectiveConfidence(fresh, now))
        assertEquals(25, MemoryQuality.effectiveConfidence(old, now))
        assertTrue(MemoryQuality.isUncertain(old, now))
    }

    @Test
    fun aReplacedMemoryHasNoConfidenceAndIsNeverActive() {
        val replaced = memory(status = MemoryStatus.SUPERSEDED)

        assertEquals(0, MemoryQuality.effectiveConfidence(replaced, now))
        assertFalse(MemoryQuality.isActive(replaced))
    }

    @Test
    fun anExpiredMemoryIsLabelledAsPossiblyOutdated() {
        val expired = memory(expiresAt = now - day)

        assertTrue(MemoryQuality.isExpired(expired, now))
        assertTrue(MemoryQuality.label(expired, now).contains("may be outdated"))
        assertTrue(MemoryQuality.effectiveConfidence(expired, now) < 80)
    }

    @Test
    fun thePromptLineNamesTheSourceAndTheUncertainty() {
        val inferred = memory(provenance = MemoryProvenance.AGENT_INFERRED, updated = now - 60 * day)
        val line = MemoryQuality.promptLine(inferred, now = now)

        assertTrue(line.startsWith("Prefers coffee"))
        assertTrue(line.contains("inferred by Aura, not confirmed"))
        assertTrue(line.contains("uncertain"))
    }
}

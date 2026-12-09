package com.aura.ai.memory

import com.aura.ai.data.local.entity.MemoryEntity
import com.aura.ai.data.local.entity.MemoryProvenance
import com.aura.ai.data.local.entity.MemoryStatus

/**
 * How much a saved memory should be trusted, and how it is described.
 *
 * The rule is the same everywhere: an owner statement stays trusted, an unconfirmed inference
 * loses confidence with age, a memory past its expiry is marked as possibly outdated, and a
 * superseded memory is never recalled. Nothing here writes to storage; the repository does that
 * from these decisions.
 */
object MemoryQuality {
    /** Below this effective confidence a memory is presented as uncertain, not as a fact. */
    const val UNCERTAIN_BELOW = 60

    private const val FOURTEEN_DAYS = 14L * 24 * 60 * 60 * 1000
    private const val EXPIRED_PENALTY = 25

    fun provenance(memory: MemoryEntity): MemoryProvenance =
        MemoryProvenance.fromName(memory.provenance)

    fun status(memory: MemoryEntity): MemoryStatus = MemoryStatus.fromName(memory.status)

    fun isActive(memory: MemoryEntity): Boolean = status(memory) == MemoryStatus.ACTIVE

    fun isExpired(memory: MemoryEntity, now: Long = System.currentTimeMillis()): Boolean =
        memory.expiresAt?.let { now >= it } == true

    /**
     * Confidence after age decay and expiry. A superseded or contradicted memory scores zero,
     * because the owner or the evidence already replaced it.
     */
    fun effectiveConfidence(memory: MemoryEntity, now: Long = System.currentTimeMillis()): Int {
        if (!isActive(memory)) return 0
        val base = memory.confidence.coerceIn(0, 100)
        val decay = if (provenance(memory).let {
                it == MemoryProvenance.AGENT_INFERRED || it == MemoryProvenance.AGENT_GENERATED
            }
        ) {
            val age = (now - memory.updatedTimestamp).coerceAtLeast(0L)
            ((age / FOURTEEN_DAYS) * 10).toInt()
        } else {
            0
        }
        val expired = if (isExpired(memory, now)) EXPIRED_PENALTY else 0
        return (base - decay - expired).coerceIn(0, 100)
    }

    /** True when the memory must be presented as an assumption rather than a fact. */
    fun isUncertain(memory: MemoryEntity, now: Long = System.currentTimeMillis()): Boolean =
        effectiveConfidence(memory, now) < UNCERTAIN_BELOW

    /** A short, honest label for the prompt and for owner-facing reports. */
    fun label(memory: MemoryEntity, now: Long = System.currentTimeMillis()): String {
        val confidence = effectiveConfidence(memory, now)
        val certainty = when {
            confidence >= 85 -> "high confidence"
            confidence >= UNCERTAIN_BELOW -> "moderate confidence"
            else -> "uncertain"
        }
        return buildString {
            append(provenance(memory).label)
            append("; ")
            append(certainty)
            if (isExpired(memory, now)) append("; may be outdated")
        }
    }

    /** One prompt line, with the label so the model can separate facts from assumptions. */
    fun promptLine(
        memory: MemoryEntity,
        maxChars: Int = 250,
        now: Long = System.currentTimeMillis(),
    ): String = "${memory.content.trim().take(maxChars)} [${label(memory, now)}]"
}

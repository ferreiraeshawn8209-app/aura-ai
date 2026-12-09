package com.aura.ai.memory

import com.aura.ai.data.local.entity.MemoryEntity

/**
 * Maintenance decisions over saved memories: find duplicates to merge, find memories that
 * contradict each other, and find the memory a stated correction replaces.
 *
 * These are decisions only. The repository applies them with status changes, so nothing is
 * deleted and every replaced memory stays on disk with the id that replaced it.
 */
object MemoryMaintenance {
    /** Two memories this alike say the same thing twice. */
    const val DUPLICATE_AT = 0.85

    /** A correction must overlap the old statement this much to replace it. */
    const val CORRECTION_AT = 0.5

    /** Two memories must overlap this much before their difference is a contradiction. */
    const val CONFLICT_AT = 0.45

    fun isDuplicate(first: MemoryEntity, second: MemoryEntity): Boolean =
        MemoryRetrieval.dice(
            MemoryRetrieval.tokens(first.content),
            MemoryRetrieval.tokens(second.content),
        ) >= DUPLICATE_AT

    /**
     * The memory that a stated correction replaces, or null when nothing saved is close enough.
     * Only an active memory can be replaced, and an identical statement is not a correction.
     */
    fun correctionTarget(
        corrected: String,
        memories: List<MemoryEntity>,
        now: Long = System.currentTimeMillis(),
    ): MemoryEntity? {
        val target = MemoryRetrieval.tokens(corrected)
        if (target.size < 2) return null
        val normalised = corrected.trim().lowercase()
        return memories.asSequence()
            .filter { MemoryQuality.isActive(it) }
            .filter { it.content.trim().lowercase() != normalised }
            .map { it to MemoryRetrieval.dice(target, MemoryRetrieval.tokens(it.content)) }
            .filter { it.second >= CORRECTION_AT }
            .maxWithOrNull(
                compareBy<Pair<MemoryEntity, Double>> { it.second }
                    .thenBy { it.first.updatedTimestamp },
            )
            ?.first
    }

    /**
     * A reason why two memories cannot both be true, or null when they are merely different.
     * Only a same-subject pair is compared, so unrelated facts never look like a conflict.
     */
    fun conflict(
        first: MemoryEntity,
        second: MemoryEntity,
    ): String? {
        if (!MemoryQuality.isActive(first) || !MemoryQuality.isActive(second)) return null
        val shared = MemoryRetrieval.dice(
            MemoryRetrieval.comparisonTokens(first.content),
            MemoryRetrieval.comparisonTokens(second.content),
        )
        if (shared < CONFLICT_AT) return null
        if (MemoryRetrieval.hasNegation(first.content) != MemoryRetrieval.hasNegation(second.content)) {
            return "same subject, one statement is negated"
        }
        val firstNumbers = MemoryRetrieval.numbers(first.content)
        val secondNumbers = MemoryRetrieval.numbers(second.content)
        if (firstNumbers.isNotEmpty() && secondNumbers.isNotEmpty() && firstNumbers != secondNumbers) {
            return "same subject, different number"
        }
        return null
    }

    /**
     * The memories to retire as duplicates of [keeperId]. The keeper is the most confident,
     * then the most important, then the oldest row, so a merge never silently promotes a guess.
     */
    fun duplicateLosers(
        memories: List<MemoryEntity>,
        now: Long = System.currentTimeMillis(),
    ): List<MemoryEntity> {
        val active = memories.filter(MemoryQuality::isActive)
        val retired = LinkedHashMap<Long, MemoryEntity>()
        for (group in groups(active)) {
            val keeper = group.maxWithOrNull(
                compareBy<MemoryEntity> { MemoryQuality.effectiveConfidence(it, now) }
                    .thenBy { it.importance }
                    .thenByDescending { it.updatedTimestamp },
            ) ?: continue
            group.filter { it.id != keeper.id }.forEach { retired[it.id] = it }
        }
        return retired.values.toList()
    }

    /** Groups memories whose contents are duplicates of each other. */
    private fun groups(memories: List<MemoryEntity>): List<List<MemoryEntity>> {
        val remaining = memories.toMutableList()
        val groups = mutableListOf<List<MemoryEntity>>()
        while (remaining.isNotEmpty()) {
            val seed = remaining.removeAt(0)
            val group = mutableListOf(seed)
            val iterator = remaining.iterator()
            while (iterator.hasNext()) {
                val candidate = iterator.next()
                if (group.any { isDuplicate(it, candidate) }) {
                    group += candidate
                    iterator.remove()
                }
            }
            groups += group
        }
        return groups.filter { it.size > 1 }
    }
}

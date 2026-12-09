package com.aura.ai.memory

import com.aura.ai.data.local.entity.MemoryEntity

/**
 * Relevance-based recall instead of "everything ever saved".
 *
 * A memory is scored from how many of the request's content words it contains, plus its saved
 * importance, its current confidence and small bonuses for recent use. When no memory matches
 * the words, the most important active memories still fill the remaining slots, because a
 * spoken follow-up such as "and what about that?" carries no topic words of its own.
 */
object MemoryRetrieval {
    private val STOP_WORDS = setOf(
        "the", "and", "for", "you", "your", "yours", "with", "that", "this", "these", "those",
        "have", "has", "had", "are", "was", "were", "from", "what", "when", "where", "who",
        "why", "how", "does", "did", "doing", "but", "all", "any", "can", "could", "would",
        "should", "about", "there", "their", "them", "then", "than", "into", "over", "under",
        "just", "very", "really", "also", "please", "aura", "tell", "give", "show", "make",
        "get", "got", "use", "used", "using", "one", "two", "our", "out", "its", "im", "ive",
        "dont", "doesnt", "isnt", "arent", "wont", "like", "want", "know", "think", "say",
        "said", "now", "still", "again", "some", "more", "most", "much", "many",
    )

    private val WORD = Regex("[^a-z0-9]+")
    private val NEGATIONS = setOf("not", "no", "never", "none", "cannot", "dont", "doesnt", "isnt")

    fun tokens(text: String): Set<String> =
        text.lowercase()
            .split(WORD)
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .toSet()

    /** Tokens that keep negations, so "does not use GitHub" can contradict "uses GitHub". */
    fun comparisonTokens(text: String): Set<String> =
        text.lowercase()
            .split(WORD)
            .filter { it.length >= 3 }
            .filter { it !in STOP_WORDS || it in NEGATIONS }
            .toSet()

    fun hasNegation(text: String): Boolean = comparisonTokens(text).any { it in NEGATIONS }

    fun numbers(text: String): List<String> = Regex("\\d+(?:\\.\\d+)?").findAll(text).map { it.value }.toList()

    fun jaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        return a.intersect(b).size.toDouble() / a.union(b).size
    }

    /** Sorensen-Dice: kinder than Jaccard to a short correction of a longer saved memory. */
    fun dice(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        return 2.0 * a.intersect(b).size / (a.size + b.size)
    }

    /** How much of the request this memory answers; 0 means it shares no content word. */
    fun score(
        memory: MemoryEntity,
        queryTokens: Set<String>,
        now: Long = System.currentTimeMillis(),
    ): Int {
        if (!MemoryQuality.isActive(memory)) return 0
        val contentTokens = tokens(memory.content)
        val matches = queryTokens.count { token ->
            contentTokens.any { saved -> saved == token || (token.length >= 4 && saved.startsWith(token)) }
        }
        if (matches == 0) return 0
        val relevance = matches * 100 / queryTokens.size
        val confidence = MemoryQuality.effectiveConfidence(memory, now)
        val recency = if (now - memory.updatedTimestamp <= RECENT_WINDOW_MS) 5 else 0
        val reuse = memory.useCount.coerceAtMost(10)
        val penalty = if (MemoryQuality.isExpired(memory, now)) 60 else 0
        return (relevance * 2) + (memory.importance.coerceIn(1, 10) * 2) + (confidence / 10) +
            recency + reuse - penalty
    }

    /**
     * Ranked recall with no empty result for an ordinary sentence. [limit] is a hard bound, and
     * nothing inactive (superseded, contradicted) can ever be returned.
     */
    fun rank(
        memories: List<MemoryEntity>,
        query: String,
        limit: Int = 8,
        now: Long = System.currentTimeMillis(),
    ): List<MemoryEntity> {
        if (limit <= 0) return emptyList()
        val active = memories.filter(MemoryQuality::isActive)
        if (active.isEmpty()) return emptyList()
        val queryTokens = tokens(query)
        val matching = active
            .map { it to score(it, queryTokens, now) }
            .filter { it.second > 0 }
            .sortedWith(
                compareByDescending<Pair<MemoryEntity, Int>> { it.second }
                    .thenByDescending { it.first.importance }
                    .thenByDescending { it.first.updatedTimestamp }
                    .thenByDescending { it.first.id },
            )
            .map { it.first }
        if (matching.size >= limit) return matching.take(limit)
        // Fill the remaining slots with the strongest active memories, so a topic-free follow-up
        // still gets context. Word matches always come first.
        val fillers = active
            .filter { candidate -> matching.none { it.id == candidate.id } }
            .sortedWith(
                compareByDescending<MemoryEntity> { MemoryQuality.effectiveConfidence(it, now) }
                    .thenByDescending { it.importance }
                    .thenByDescending { it.updatedTimestamp },
            )
        return (matching + fillers).take(limit)
    }

    private const val RECENT_WINDOW_MS = 7L * 24 * 60 * 60 * 1000
}

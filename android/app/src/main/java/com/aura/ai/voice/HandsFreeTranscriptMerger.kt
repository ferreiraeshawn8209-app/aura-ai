package com.aura.ai.voice

/** Combines the offline listener's early words with a stronger final transcript. */
internal object HandsFreeTranscriptMerger {
    fun merge(offlinePrefix: String, platformTranscript: String): String {
        val prefix = offlinePrefix.trim()
        val final = platformTranscript.trim()
        if (prefix.isBlank()) return final.take(MAX_TRANSCRIPT_LENGTH)
        if (final.isBlank()) return prefix.take(MAX_TRANSCRIPT_LENGTH)

        val prefixWords = prefix.words()
        val finalWords = final.words()
        if (prefixWords.isEmpty() || finalWords.isEmpty()) return final.take(MAX_TRANSCRIPT_LENGTH)

        // Android's final result can occasionally stop at an early pause even
        // though one of the live hypotheses already contains the rest. Keep that
        // longer hypothesis when the final is an exact, shorter prefix; otherwise
        // prefer Android's final transcript when both recognizers start together.
        if (prefixWords.first() == finalWords.first()) {
            val finalIsTruncatedPrefix = finalWords.size < prefixWords.size &&
                prefixWords.take(finalWords.size) == finalWords
            return (if (finalIsTruncatedPrefix) prefix else final).take(MAX_TRANSCRIPT_LENGTH)
        }

        val maxOverlap = minOf(prefixWords.size, finalWords.size)
        val overlap = (maxOverlap downTo 1).firstOrNull { count ->
            prefixWords.takeLast(count) == finalWords.take(count)
        } ?: 0
        if (overlap == 0) {
            val sharedWords = prefixWords.toSet().intersect(finalWords.toSet()).size
            val shorterWordCount = minOf(prefixWords.size, finalWords.size)
            if (sharedWords >= 2 && sharedWords * 2 >= shorterWordCount) {
                return final.take(MAX_TRANSCRIPT_LENGTH)
            }
        }
        return (prefixWords + finalWords.drop(overlap))
            .joinToString(" ")
            .take(MAX_TRANSCRIPT_LENGTH)
    }

    /** Prefer the ranked final hypothesis that best matches Android's live partial transcript. */
    fun selectFinal(
        candidates: List<String>,
        liveHypothesis: String,
        preferredCommandMatch: (String) -> Boolean = { false },
    ): String {
        val usable = candidates.map(String::trim).filter(String::isNotBlank).distinct()
        if (usable.isEmpty()) return ""
        // Prefer a transcript that unambiguously matches a deterministic local
        // command. Android's live partial can be wrong even when a later ranked
        // alternative contains the correct phrase.
        usable.firstOrNull(preferredCommandMatch)?.let { return it.take(MAX_TRANSCRIPT_LENGTH) }
        if (liveHypothesis.isBlank() || usable.size == 1) return usable.first().take(MAX_TRANSCRIPT_LENGTH)

        val liveWords = liveHypothesis.words()
        return usable.withIndex()
            .maxByOrNull { (_, candidate) ->
                val candidateWords = candidate.words()
                val sharedWords = liveWords.toSet().intersect(candidateWords.toSet()).size
                val matchingPrefixLength = liveWords.zip(candidateWords)
                    .takeWhile { (live, final) -> live == final }
                    .size
                sharedWords * 2 + matchingPrefixLength * 3
            }
            ?.value
            ?.take(MAX_TRANSCRIPT_LENGTH)
            .orEmpty()
    }

    /** Keep a complete deterministic command from any recognizer stage. */
    fun selectDeterministicCommand(
        offlinePrefix: String,
        candidates: List<String>,
        liveHypothesis: String,
        matchesCommand: (String) -> Boolean,
    ): String? {
        val usableCandidates = candidates.map(String::trim).filter(String::isNotBlank).distinct()
        usableCandidates.firstOrNull(matchesCommand)?.let { return it.take(MAX_TRANSCRIPT_LENGTH) }

        usableCandidates.asSequence()
            .map { merge(offlinePrefix, it) }
            .firstOrNull(matchesCommand)
            ?.let { return it.take(MAX_TRANSCRIPT_LENGTH) }

        val partial = liveHypothesis.trim()
        if (partial.isNotBlank() && matchesCommand(partial)) return partial.take(MAX_TRANSCRIPT_LENGTH)

        val mergedPartial = merge(offlinePrefix, partial)
        if (mergedPartial.isNotBlank() && matchesCommand(mergedPartial)) {
            return mergedPartial.take(MAX_TRANSCRIPT_LENGTH)
        }

        return offlinePrefix.trim()
            .takeIf { it.isNotBlank() && matchesCommand(it) }
            ?.take(MAX_TRANSCRIPT_LENGTH)
    }

    fun fallback(offlinePrefix: String): String {
        val candidate = offlinePrefix.trim()
        return candidate.takeIf { it.words().size >= MIN_FALLBACK_WORDS && it.length >= MIN_FALLBACK_LENGTH }
            ?.take(MAX_TRANSCRIPT_LENGTH)
            .orEmpty()
    }

    /**
     * Accept a live platform partial as the command only after end-of-speech.
     * If recognition failed early, require a substantial multiword hypothesis
     * before using it as a recovery transcript.
     */
    fun partialIfUsable(partial: String, speechEnded: Boolean): String {
        val candidate = partial.trim()
        if (candidate.isBlank()) return ""
        return if (speechEnded) candidate.take(MAX_TRANSCRIPT_LENGTH) else fallback(candidate)
    }

    /** Keeps the fullest live hypothesis until a final transcript arrives. */
    fun bestPartial(previous: String, candidate: String): String {
        val current = previous.trim()
        val next = candidate.trim()
        if (next.isBlank()) return current.take(MAX_TRANSCRIPT_LENGTH)
        if (current.isBlank()) return next.take(MAX_TRANSCRIPT_LENGTH)

        val currentWordCount = current.words().size
        val nextWordCount = next.words().size
        return (if (nextWordCount >= currentWordCount) next else current).take(MAX_TRANSCRIPT_LENGTH)
    }

    /** Prefer Android's final transcript over a possibly inaccurate live preview.
     * Keep the preview only when the recognizer's final is an exact, shorter prefix.
     */
    fun preferFinalHypothesis(liveHypothesis: String, finalTranscript: String): String {
        val live = liveHypothesis.trim()
        val final = finalTranscript.trim()
        if (live.isBlank()) return final.take(MAX_TRANSCRIPT_LENGTH)
        if (final.isBlank()) return live.take(MAX_TRANSCRIPT_LENGTH)

        val liveWords = live.words()
        val finalWords = final.words()
        val finalIsTruncatedPrefix = finalWords.size < liveWords.size &&
            liveWords.take(finalWords.size) == finalWords
        return (if (finalIsTruncatedPrefix) live else final).take(MAX_TRANSCRIPT_LENGTH)
    }

    private fun String.words(): List<String> = lowercase()
        .split(WORD_SEPARATOR)
        .filter(String::isNotBlank)

    private const val MAX_TRANSCRIPT_LENGTH = 700
    private const val MIN_FALLBACK_WORDS = 2
    private const val MIN_FALLBACK_LENGTH = 6
    private val WORD_SEPARATOR = Regex("[^\\p{L}\\p{N}]+")
}

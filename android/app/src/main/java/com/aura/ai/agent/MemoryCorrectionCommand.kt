package com.aura.ai.agent

/**
 * Recognises an explicit correction of a saved memory, such as "no, I prefer tea" or
 * "actually my name is Shawn". Only an explicit correction phrase matches, so an ordinary
 * "no" answer in conversation never rewrites memory.
 */
internal object MemoryCorrectionCommand {
    private val prefixes = listOf(
        Regex("^(?:no|nope|wrong)[,.]?\\s+(?:actually[,.]?\\s+)?(.+)$", RegexOption.IGNORE_CASE),
        Regex("^actually[,.]?\\s+(.+)$", RegexOption.IGNORE_CASE),
        Regex("^(?:that'?s|that is) (?:wrong|not right|incorrect)[,.]?\\s+(.+)$", RegexOption.IGNORE_CASE),
        Regex("^(?:correction|correct that)[:,-]?\\s+(.+)$", RegexOption.IGNORE_CASE),
        Regex("^i (?:meant|mean|said)[:,]?\\s+(.+)$", RegexOption.IGNORE_CASE),
        Regex("^(?:remember|memorize|memorise) (?:this )?instead[:,]?\\s+(.+)$", RegexOption.IGNORE_CASE),
    )

    /** Replies that start with "no" but correct nothing. */
    private val nonCorrections = setOf(
        "thanks", "thank you", "problem", "worries", "i'm fine", "im fine", "i am fine",
        "it's fine", "its fine", "nothing", "never mind", "nevermind", "not now",
    )

    fun extract(request: String): String? {
        val text = request.trim()
        if (text.isEmpty() || text.endsWith("?")) return null
        val corrected = prefixes.firstNotNullOfOrNull { pattern ->
            pattern.matchEntire(text)?.groupValues?.get(1)?.trim()?.trimEnd('.', ',', ';', '!')
        } ?: return null
        if (corrected.length !in 3..2_000) return null
        if (corrected.lowercase().trim() in nonCorrections) return null
        if (corrected.split(Regex("\\s+")).size < 2 && corrected.none(Char::isDigit)) return null
        if (MemoryTeachingCommand.isSensitive(corrected)) return null
        return corrected
    }
}

package com.aura.ai.agent

/** Only an explicit teaching request creates a fact; questions never do. */
internal object MemoryTeachingCommand {
    const val REDACTED_HISTORY_TEXT = "[Sensitive memory request redacted]"

    private val command = Regex(
        "^(?:please\\s+)?(?:remember|memorize|memorise)\\s+(?:that\\s+)?(.+)$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val sensitiveContent = Regex(
        "\\b(?:api[\\s_-]*key|password|passcode|secret|access[\\s_-]*token|refresh[\\s_-]*token|credential|private[\\s_-]*key|bearer)\\b|\\bsk-[a-z0-9_-]{12,}\\b",
        RegexOption.IGNORE_CASE,
    )

    /** True only for an explicit memory command, so unrelated requests are unaffected. */
    fun isSensitiveTeachingRequest(request: String): Boolean {
        val fact = command.matchEntire(request.trim())?.groupValues?.get(1)?.trim() ?: return false
        return sensitiveContent.containsMatchIn(fact)
    }

    /** Shared with the correction path, so neither can save a credential as memory. */
    internal fun isSensitive(text: String): Boolean = sensitiveContent.containsMatchIn(text)

    /** Keep explicit credential-teaching attempts out of persistent chat history. */
    fun redactForHistory(request: String): String =
        if (isSensitiveTeachingRequest(request)) REDACTED_HISTORY_TEXT else request

    fun extract(request: String): String? {
        val text = request.trim()
        if (text.endsWith("?")) return null
        val fact = command.matchEntire(text)?.groupValues?.get(1)?.trim() ?: return null
        if (fact.length !in 3..2000 || fact.equals("that", ignoreCase = true)) return null
        if (Regex("^(?:to|how|when|where|what|who|whether)\\b", RegexOption.IGNORE_CASE).containsMatchIn(fact)) return null
        if (sensitiveContent.containsMatchIn(fact)) return null
        return fact
    }
}

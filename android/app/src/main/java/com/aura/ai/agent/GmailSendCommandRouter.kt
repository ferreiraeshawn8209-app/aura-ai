package com.aura.ai.agent

/** Deterministic route for complete, explicit send-email commands. */
internal object GmailSendCommandRouter {
    private val sendEmail = Regex("^(please\\s+)?send\\s+(?:an?\\s+)?email\\b", RegexOption.IGNORE_CASE)
    private val recipient = Regex("\\bto\\s+([A-Z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Z0-9.-]+\\.[A-Z]{2,})", RegexOption.IGNORE_CASE)
    // Only split on explicit field labels. A word like "body" or "message" can
    // naturally appear inside a subject or message, so treating it as a delimiter
    // without a colon/equal sign can silently change the email being sent.
    private val subject = Regex("\\bsubject\\s*[:=]\\s*(.+?)(?=\\s+(?:body|message)\\s*[:=]\\s*|$)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val body = Regex("\\b(?:body|message)\\s*[:=]\\s*(.+)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    fun route(text: String): PlanStep? {
        val request = text.trim()
        if (!sendEmail.containsMatchIn(request)) return null
        val to = recipient.find(request)?.groupValues?.get(1)?.trim() ?: return null
        val subjectText = subject.find(request)?.groupValues?.get(1)?.trim()?.trim('"', '\'') ?: return null
        val bodyText = body.find(request)?.groupValues?.get(1)?.trim()?.trim('"', '\'') ?: return null
        if (subjectText.isBlank() || bodyText.isBlank()) return null
        return PlanStep(
            index = 0,
            description = "Send the explicitly requested email through Gmail",
            tool = "send_gmail_email",
            args = mapOf("recipient" to to, "subject" to subjectText, "body" to bodyText),
            verify = "Gmail returns a sent message ID for the requested recipient",
        )
    }
}

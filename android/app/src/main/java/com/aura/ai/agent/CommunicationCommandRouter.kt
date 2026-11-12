package com.aura.ai.agent

/** Deterministic routes for broad requests to read Gmail and Android communication previews. */
internal object CommunicationCommandRouter {
    private val readVerb = Regex("^(please\\s+)?(read|show|check|summari[sz]e|search|find)\\b", RegexOption.IGNORE_CASE)
    private val communication = Regex("\\b(message|messages|sms|text|texts|email|emails|gmail|inbox)\\b", RegexOption.IGNORE_CASE)
    private val email = Regex("\\b(email|emails|gmail|inbox)\\b", RegexOption.IGNORE_CASE)
    private val sms = Regex("\\b(message|messages|sms|text|texts)\\b", RegexOption.IGNORE_CASE)
    private val previews = Regex("\\b(notification\\s+previews?|message\\s+previews?)\\b", RegexOption.IGNORE_CASE)
    private val targetedSearch = Regex("\\b(from|subject|after|before|newer:|older:|label:)\\b", RegexOption.IGNORE_CASE)

    fun route(text: String): List<PlanStep>? {
        val request = text.trim()
        if (!readVerb.containsMatchIn(request) || !communication.containsMatchIn(request)) return null

        val asksForEmail = email.containsMatchIn(request)
        val asksForSms = sms.containsMatchIn(request)
        val asksForPreviews = previews.containsMatchIn(request)
        if (asksForEmail && targetedSearch.containsMatchIn(request)) return null

        val limit = if (Regex("\\b(latest|last|most recent)\\b", RegexOption.IGNORE_CASE).containsMatchIn(request)) "1" else "5"
        return buildList {
            if (asksForEmail && !asksForPreviews) {
                add(
                    PlanStep(
                        index = size,
                        description = "Read recent Gmail inbox messages",
                        tool = "read_gmail_inbox",
                        args = mapOf("limit" to limit),
                        verify = "Gmail returns messages allowed by the user's read-only authorization",
                    ),
                )
            }
            if (asksForSms || asksForPreviews || !asksForEmail) {
                add(
                    PlanStep(
                        index = size,
                        description = "Read recent SMS and message notification previews",
                        tool = "read_recent_message_previews",
                        args = mapOf("limit" to limit),
                        verify = "Saved notification snippets are returned, or the tool explains how to enable access",
                    ),
                )
            }
        }
    }
}

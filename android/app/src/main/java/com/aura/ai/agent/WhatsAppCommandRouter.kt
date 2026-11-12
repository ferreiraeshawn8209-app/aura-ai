package com.aura.ai.agent

/** Deterministic entry points for opening WhatsApp and preparing a user-approved message. */
internal object WhatsAppCommandRouter {
    private val openCommand = Regex(
        "^(?:please\\s+)?(?:open|launch|start)(?:\\s+the)?\\s+whats?\\s*app[.!?]*$",
        RegexOption.IGNORE_CASE,
    )
    private val number = Regex("(?<!\\w)\\+?\\d[\\d ()-]{5,}\\d(?!\\w)")
    private val messageSeparator = "(?:saying|that says|with (?:this )?message)"
    private val messageTo = Regex(
        "^(?:please\\s+)?(?:send|text|message)\\s+(?:(?:a|an)\\s+)?(?:whats?\\s*app)\\s+(?:message|text)\\s+to\\s+(.+?)\\s+$messageSeparator\\s*[:=,-]?\\s*(.+)$",
        RegexOption.IGNORE_CASE,
    )
    private val textOnWhatsApp = Regex(
        "^(?:please\\s+)?(?:send|text|message)\\s+(?:(?:a\\s+)?(?:(?:whats?\\s*app\\s+)?(?:message|text))\\s+)?(?:to\\s+)?(.+?)\\s+on\\s+whats?\\s*app\\s+$messageSeparator\\s*[:=,-]?\\s*(.+)$",
        RegexOption.IGNORE_CASE,
    )
    private val whatsappTo = Regex(
        "^(?:please\\s+)?whats?\\s*app\\s+(?:message\\s+)?to\\s+(.+?)\\s+$messageSeparator\\s*[:=,-]?\\s*(.+)$",
        RegexOption.IGNORE_CASE,
    )

    fun route(text: String): PlanStep? {
        val request = text.trim().trimEnd('.')
        if (openCommand.matches(request)) {
            return PlanStep(
                index = 0,
                description = "Open WhatsApp",
                tool = "open_whatsapp",
                args = emptyMap(),
                verify = "Android accepts a launch request for WhatsApp; no message is sent",
            )
        }

        val match = listOf(messageTo, textOnWhatsApp, whatsappTo)
            .firstNotNullOfOrNull { it.find(request) } ?: return null
        val recipient = match.groupValues[1].trim().trim('"', '\'')
        val message = match.groupValues[2].trim().trim('"', '\'')
        if (recipient.isBlank() || message.isBlank()) return null

        val phoneNumber = number.find(recipient)?.value?.takeIf { it.count(Char::isDigit) >= 7 }
        val (tool, args, recipientDescription) = if (phoneNumber != null) {
            Triple(
                "compose_whatsapp_message",
                mapOf("phone_number" to phoneNumber, "message" to message),
                "the exact supplied number",
            )
        } else {
            val contactName = recipient
                .replace(Regex("\\s+(?:on|at)\\s+(?:his|her|the)\\s+(?:mobile|cell|home|work)$", RegexOption.IGNORE_CASE), "")
                .trim()
            if (contactName.isBlank()) return null
            Triple(
                "compose_whatsapp_saved_contact",
                mapOf("contact_name" to contactName, "phone_type" to "", "phone_ending" to "", "message" to message),
                "a uniquely resolved saved contact",
            )
        }
        return PlanStep(
            index = 0,
            description = "Prepare the exact WhatsApp message",
            tool = tool,
            args = args,
            verify = "Android opens WhatsApp for $recipientDescription with the exact text ready for user review; the user must tap Send",
        )
    }
}

package com.aura.ai.agent

/** Deterministic parsing for explicit, contact-named call and text commands. */
internal object ContactCommandRouter {
    private val phoneNumber = Regex("(?<!\\w)\\+?\\d[\\d ()-]{5,}\\d(?!\\w)")
    private val phoneEndingHint = Regex("\\b(?:ending|last\\s+(?:four|4))\\s+(\\d{2,4})\\b", RegexOption.IGNORE_CASE)
    private val phoneTypeHint = Regex("\\b(mobile|cell|home|work)\\b", RegexOption.IGNORE_CASE)

    fun callContactStep(text: String): PlanStep? {
        if (!Regex("^(please\\s+)?(call|phone)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) return null
        if (phoneNumber.find(text)?.value?.count(Char::isDigit)?.let { it >= 7 } == true) return null
        val phoneType = phoneTypeHint.find(text)?.value.orEmpty()
        val phoneEnding = phoneEndingHint.find(text)?.groupValues?.get(1).orEmpty()
        val name = text
            .replace(Regex("^(please\\s+)?(call|phone)\\s+(?:my\\s+(?:client|contact)\\s+)?", RegexOption.IGNORE_CASE), "")
            .stripPhoneSelectionHints()
            .trim()
            .trimEnd('.', ',', '!')
        if (name.isBlank()) return null
        return PlanStep(
            0,
            "Resolve the saved contact and place the requested call",
            "call_saved_contact",
            mapOf("contact_name" to name, "phone_type" to phoneType, "phone_ending" to phoneEnding),
            "A unique saved contact and phone number are resolved before Android starts the call",
        )
    }

    fun textContactStep(text: String): PlanStep? {
        if (!Regex("^(please\\s+)?(send|text)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) return null
        if (!Regex("\\b(saying|that says|with (?:this )?message)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) return null
        if (phoneNumber.containsMatchIn(text)) return null

        val match = Regex(
            "^(please\\s+)?(send|text)\\s+(?:(?:(?:a|an)\\s+)?(?:sms|text|message)\\s+to\\s+)?(.+?)\\s+(?:saying|that says|with (?:this )?message)\\s*[:=,-]?\\s*(.+)$",
            RegexOption.IGNORE_CASE,
        ).find(text) ?: return null
        val recipient = match.groupValues[3].trim().trim('"', '\'')
        val phoneType = phoneTypeHint.find(recipient)?.value.orEmpty()
        val phoneEnding = phoneEndingHint.find(recipient)?.groupValues?.get(1).orEmpty()
        val name = recipient.stripPhoneSelectionHints().trim()
        val message = match.groupValues[4].trim().trim('"', '\'')
        if (name.isBlank() || message.isBlank()) return null
        return PlanStep(
            0,
            "Resolve the saved contact and send the exact requested SMS",
            "text_saved_contact",
            mapOf("contact_name" to name, "phone_type" to phoneType, "phone_ending" to phoneEnding, "message" to message),
            "A unique saved contact and phone number are resolved before Android submits the exact message",
        )
    }

    private fun String.stripPhoneSelectionHints(): String = this
        .replace(Regex("\\s+(?:number\\s+)?(?:ending|last\\s+(?:four|4))\\s+\\d{2,4}$", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s+(?:(?:on|at)\\s+)?(?:(?:his|her|the)\\s+)?(?:mobile|cell|home|work)(?:\\s+phone)?$", RegexOption.IGNORE_CASE), "")
}

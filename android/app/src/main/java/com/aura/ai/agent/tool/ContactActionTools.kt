package com.aura.ai.agent.tool

import com.aura.ai.communications.ContactLookup
import com.aura.ai.communications.PhoneContactRepository
import javax.inject.Inject

class CallContactTool @Inject constructor(
    private val contacts: PhoneContactRepository,
    private val call: StartPhoneCallTool,
) : Tool {
    override val name = "call_saved_contact"
    override val description = "Call a saved phone contact by the exact name the user gave after the user explicitly asks to place a call. Requires Android Contacts and Phone access. If more than one contact or number matches, ask the user to choose before calling."
    override val parameters = mapOf(
        "contact_name" to "Exact saved contact name specified by the user",
        "phone_type" to "Optional number label the user selected, such as mobile, home, or work",
        "phone_ending" to "Optional last digits the user supplied to disambiguate a saved number",
    )

    override suspend fun execute(args: Map<String, String>): ToolResult = when (
        val result = contacts.lookup(args["contact_name"].orEmpty(), args["phone_type"].orEmpty(), args["phone_ending"].orEmpty())
    ) {
        is ContactLookup.Found -> call.execute(mapOf("phone_number" to result.phone.number)).let { outcome ->
            if (outcome.success) ToolResult(true, "Android started the requested call. Whether the other person answered is not verified.") else outcome
        }
        is ContactLookup.Ambiguous -> ToolResult(false, "", "Several saved contact or number matches were found: ${result.choices.joinToString("; ")}. Ask which one to use, then repeat the call request.")
        ContactLookup.NoPermission -> ToolResult(false, "", "Contacts access is off. Enable it in More > Assistant access, then ask again.")
        ContactLookup.NotFound -> ToolResult(false, "", "I couldn't find a saved contact named '${args["contact_name"].orEmpty()}'. Check the contact name or give me the phone number.")
        ContactLookup.NoPhoneNumber -> ToolResult(false, "", "That saved contact has no phone number.")
        is ContactLookup.Failed -> ToolResult(false, "", result.message)
    }
}

class TextSavedContactTool @Inject constructor(
    private val contacts: PhoneContactRepository,
    private val send: SendTextMessageTool,
) : Tool {
    override val name = "text_saved_contact"
    override val description = "Send the exact SMS the user supplied to a saved phone contact by the exact name they gave. Requires Android Contacts and SMS access. If more than one contact or number matches, ask the user to choose before sending."
    override val parameters = mapOf(
        "contact_name" to "Exact saved contact name specified by the user",
        "phone_type" to "Optional number label the user selected, such as mobile, home, or work",
        "phone_ending" to "Optional last digits the user supplied to disambiguate a saved number",
        "message" to "Exact SMS content the user asked to send",
    )

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val message = args["message"].orEmpty().trim()
        if (message.isBlank()) return ToolResult(false, "", "Provide the exact SMS text to send.")
        return when (val result = contacts.lookup(args["contact_name"].orEmpty(), args["phone_type"].orEmpty(), args["phone_ending"].orEmpty())) {
            is ContactLookup.Found -> send.execute(mapOf("phone_number" to result.phone.number, "message" to message)).let { outcome ->
            if (outcome.success) ToolResult(true, "The SMS composer is open for ${result.phone.number}. Review the recipient and text, then tap Send to confirm.") else outcome
            }
            is ContactLookup.Ambiguous -> ToolResult(false, "", "Several saved contact or number matches were found: ${result.choices.joinToString("; ")}. Ask which one to use, then repeat the send request.")
            ContactLookup.NoPermission -> ToolResult(false, "", "Contacts access is off. Enable it in More > Assistant access, then ask again.")
            ContactLookup.NotFound -> ToolResult(false, "", "I couldn't find a saved contact named '${args["contact_name"].orEmpty()}'. Check the contact name or give me the phone number.")
            ContactLookup.NoPhoneNumber -> ToolResult(false, "", "That saved contact has no phone number.")
            is ContactLookup.Failed -> ToolResult(false, "", result.message)
        }
    }
}

class WhatsAppSavedContactTool @Inject constructor(
    private val contacts: PhoneContactRepository,
    private val compose: ComposeWhatsAppMessageTool,
) : Tool {
    override val name = "compose_whatsapp_saved_contact"
    override val description = "Prepare a WhatsApp message for a saved contact by the exact name the user gave. Requires Contacts access. If more than one contact or number matches, ask the user to choose. WhatsApp opens with the exact message; the user must review it and tap Send."
    override val parameters = mapOf(
        "contact_name" to "Exact saved contact name specified by the user",
        "phone_type" to "Optional number label selected by the user, such as mobile, home, or work",
        "phone_ending" to "Optional last digits supplied to disambiguate a saved number",
        "message" to "Exact WhatsApp message text the user asked to prepare",
    )

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val message = args["message"].orEmpty().trim()
        if (message.isBlank()) return ToolResult(false, "", "Provide the exact WhatsApp message text to prepare.")
        return when (val result = contacts.lookup(args["contact_name"].orEmpty(), args["phone_type"].orEmpty(), args["phone_ending"].orEmpty())) {
            is ContactLookup.Found -> compose.execute(mapOf("phone_number" to result.phone.number, "message" to message)).let { outcome ->
                if (outcome.success) ToolResult(true, "WhatsApp is open for ${result.name}. Review the recipient and text, then tap Send. Aura did not send it.") else outcome
            }
            is ContactLookup.Ambiguous -> ToolResult(false, "", "Several saved contact or number matches were found: ${result.choices.joinToString("; ")}. Ask which one to use, then repeat the request.")
            ContactLookup.NoPermission -> ToolResult(false, "", "Contacts access is off. Enable it in More > Assistant access, then ask again.")
            ContactLookup.NotFound -> ToolResult(false, "", "I couldn't find a saved contact named '${args["contact_name"].orEmpty()}'. Check the name or provide the full international phone number.")
            ContactLookup.NoPhoneNumber -> ToolResult(false, "", "That saved contact has no phone number.")
            is ContactLookup.Failed -> ToolResult(false, "", result.message)
        }
    }
}

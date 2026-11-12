package com.aura.ai.ui.chat

/** Shows the in-app permission setup link only for communication permission failures. */
internal object ChatPermissionActionPolicy {
    private val assistantAccessMessages = listOf(
        "Phone call access is off",
        "SMS access is off",
        "Contacts access is off",
    )

    fun shouldOfferAssistantAccess(isError: Boolean, message: String): Boolean =
        isError && assistantAccessMessages.any { message.contains(it, ignoreCase = true) }
}

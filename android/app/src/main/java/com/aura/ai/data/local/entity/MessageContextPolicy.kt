package com.aura.ai.data.local.entity

/** Keeps failed assistant attempts visible in chat without sending them as successful context. */
internal object MessageContextPolicy {
    const val FAILED_TRACE_JSON = "{\"error\":true}"
    const val INTERRUPTED_TRACE_JSON = "{\"interrupted\":true}"

    fun isFailedAssistant(role: MessageRole, traceJson: String?): Boolean =
        role == MessageRole.ASSISTANT && traceJson == FAILED_TRACE_JSON

    fun isInterruptedAssistant(role: MessageRole, traceJson: String?): Boolean =
        role == MessageRole.ASSISTANT && traceJson == INTERRUPTED_TRACE_JSON

    fun includeInConversationContext(role: MessageRole, traceJson: String?): Boolean =
        (role == MessageRole.USER || role == MessageRole.ASSISTANT) && !isFailedAssistant(role, traceJson)

    fun assistantTrace(failed: Boolean): String? = FAILED_TRACE_JSON.takeIf { failed }

    fun interruptedAssistantTrace(): String = INTERRUPTED_TRACE_JSON
}

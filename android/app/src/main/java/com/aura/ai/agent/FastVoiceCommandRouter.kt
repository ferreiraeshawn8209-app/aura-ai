package com.aura.ai.agent

/** Answers small deterministic voice requests locally before starting a model call. */
internal object FastVoiceCommandRouter {
    fun answer(request: String): String? =
        ClockCommandRouter.answer(request)
            ?: SimpleArithmeticCommandRouter.answer(request)
}

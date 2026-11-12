package com.aura.ai.data.remote.ollama

/** Keeps a local model ready for follow-up voice turns without keeping it loaded indefinitely. */
internal object OllamaKeepAlivePolicy {
    fun resolve(
        isCloud: Boolean,
        userPrefersWarmModel: Boolean,
        handsFreeSessionActive: Boolean,
        unloadAfterResponse: Boolean = false,
    ): String? = when {
        isCloud -> null
        unloadAfterResponse -> UNLOAD_AFTER_RESPONSE
        userPrefersWarmModel || handsFreeSessionActive -> WARM_DURATION
        else -> UNLOAD_AFTER_RESPONSE
    }

    private const val WARM_DURATION = "10m"
    private const val UNLOAD_AFTER_RESPONSE = "0"
}

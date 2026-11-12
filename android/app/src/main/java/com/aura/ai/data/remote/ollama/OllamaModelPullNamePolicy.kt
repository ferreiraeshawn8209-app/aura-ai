package com.aura.ai.data.remote.ollama

/** Accepts Ollama library names and optional tags, including namespaced models. */
internal object OllamaModelPullNamePolicy {
    private val modelName = Regex(
        "^[A-Za-z0-9][A-Za-z0-9._-]*(?:/[A-Za-z0-9][A-Za-z0-9._-]*)*(?::[A-Za-z0-9][A-Za-z0-9._-]*)?$",
    )

    fun normalize(value: String): String? = value.trim().takeIf {
        it.length <= MAX_MODEL_NAME_LENGTH && modelName.matches(it)
    }

    private const val MAX_MODEL_NAME_LENGTH = 160
}

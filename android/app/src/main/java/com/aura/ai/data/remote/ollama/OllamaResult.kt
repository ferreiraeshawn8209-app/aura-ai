package com.aura.ai.data.remote.ollama

/**
 * A typed outcome for every Ollama interaction. The agent and UI branch on this
 * instead of catching raw exceptions, so failures surface as actionable guidance
 * rather than stack traces.
 */
sealed interface OllamaResult<out T> {
    data class Success<T>(val value: T) : OllamaResult<T>
    data class Failure(val error: OllamaError) : OllamaResult<Nothing>
}

internal object OllamaWindowsModelLocationGuidance {
    const val SETTINGS_LABEL = "Ollama > Settings > Model location"
    const val DEFAULT_PATH = "%USERPROFILE%\\.ollama\\models"
    const val SAFE_RESTART = "Quit and reopen the existing Ollama tray app"
    const val NO_SECOND_SERVER = "do not start a second server"
}

sealed class OllamaError(val message: String) {
    /** The configured address cannot be a destination from this Android device. */
    data class InvalidEndpoint(val detail: String) :
        OllamaError("Ollama address is invalid: ${detail.take(300)}")

    /** Host is set but nothing answered — wrong IP/port, server down, or firewall. */
    data class Unreachable(val host: String, val cause: String) :
        OllamaError(
            "Can't reach Ollama at $host. Check that the PC is awake, both devices are on the same Wi-Fi, and Aura uses the PC's LAN address and Ollama port. " +
                "If `ollama serve` says the port is already in use, a server is already running; don't start another. ($cause)",
        )

    /** A quick status/model-list probe should not inherit the long chat timeout. */
    data class ConnectionTimeout(val seconds: Int) :
        OllamaError("Ollama did not answer the connection check within ${seconds}s. Check the PC address, server, and firewall, then retry.")

    /** Connected, but the requested model isn't pulled on the server. */
    data class ModelNotFound(val model: String, val hostedCloud: Boolean = false) :
        OllamaError(
            if (hostedCloud) {
                "Ollama Cloud model \"$model\" isn't available. Check the exact model ID in Aura Settings > Ollama Gemma 4 Cloud and try again."
            } else {
                "Model \"$model\" isn't available from this Ollama server. Refresh the model list in Aura Settings. " +
                    "If it's already downloaded on Windows, choose the existing folder in ${OllamaWindowsModelLocationGuidance.SETTINGS_LABEL} " +
                    "(default: ${OllamaWindowsModelLocationGuidance.DEFAULT_PATH}). ${OllamaWindowsModelLocationGuidance.SAFE_RESTART}, then tap Refresh; " +
                    "${OllamaWindowsModelLocationGuidance.NO_SECOND_SERVER}. Otherwise download it from Aura Settings."
            },
        )

    /** Server answered with a non-2xx status. */
    data class Http(val code: Int, val body: String) :
        OllamaError("Ollama returned HTTP $code: ${body.take(300)}")

    /** Request exceeded the configured timeout — common with big models on cold start. */
    data class Timeout(val seconds: Int) :
        OllamaError("The model request timed out after ${seconds}s. Raise the request timeout in Settings or try again.")

    data object MissingCloudKey :
        OllamaError("Cloud API key is missing. Add it in Settings, or switch back to Ollama.")

    data class CloudFailure(val detail: String) :
        OllamaError("Cloud model request failed: ${detail.take(300)}")

    /** Malformed/unexpected payload. */
    data class Malformed(val detail: String) :
        OllamaError("Unexpected response from Ollama: $detail")

    /** No model has been selected yet. */
    data object NoModelSelected :
        OllamaError("No model selected. Choose a model in Settings first.")
}

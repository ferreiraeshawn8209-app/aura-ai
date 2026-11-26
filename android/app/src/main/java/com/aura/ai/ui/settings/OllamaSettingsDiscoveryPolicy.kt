package com.aura.ai.ui.settings

import java.net.URI
import java.util.Locale
import com.aura.ai.data.settings.AiProvider
import com.aura.ai.data.settings.PreferredLocalModel
import com.aura.ai.data.remote.ollama.OllamaEndpointPolicy
import com.aura.ai.data.remote.ollama.OllamaEndpointValidation
import com.aura.ai.data.remote.ollama.OllamaPhysicalDeviceAddressRecoveryPolicy
import com.aura.ai.data.remote.ollama.OllamaModel
import com.aura.ai.data.remote.ollama.OllamaWindowsModelLocationGuidance
import com.aura.ai.dj.remote.VirtualDjHost

/** Auto-refresh local Ollama once when Settings opens for a saved local choice. */
internal object OllamaSettingsDiscoveryPolicy {
    fun shouldAutoDiscover(
        provider: AiProvider,
        isInitialSettingsEmission: Boolean,
        localProviderSelectionInitiated: Boolean = false,
        hasSavedLocalModel: Boolean = false,
    ): Boolean =
        isInitialSettingsEmission && !localProviderSelectionInitiated &&
            (provider == AiProvider.OLLAMA || hasSavedLocalModel)
}

/**
 * Keep a user's installed-model choice and never substitute another model for it.
 *
 * A saved model the PC no longer lists resolves to null, which callers must surface as a missing
 * model. The only automatic choice is the initial one: with nothing saved, prefer WizardLM when
 * the PC lists it, otherwise the first installed model so a fresh install still has a route.
 */
internal object OllamaModelSelectionPolicy {
    fun resolve(models: List<OllamaModel>, savedModel: String?): String? {
        val requested = savedModel?.trim()?.takeIf(String::isNotBlank)
        if (requested != null) {
            return models.firstOrNull { it.name.equals(requested, ignoreCase = true) }?.name
                ?: MODEL_ALIASES[requested.lowercase(Locale.ROOT)]?.let { alias ->
                    models.firstOrNull { it.name.equals(alias, ignoreCase = true) }?.name
                }
        }
        return models.firstOrNull { it.name.equals(PreferredLocalModel.TAG, ignoreCase = true) }?.name
            ?: models.firstOrNull()?.name
    }

    /** The tag the PC actually lists, used to explain a missing model without guessing. */
    fun installedNames(models: List<OllamaModel>): List<String> = models.map { it.name }

    fun isAvailable(models: List<OllamaModel>, selectedModel: String?): Boolean {
        val requested = selectedModel?.trim()?.takeIf(String::isNotBlank) ?: return false
        if (models.any { it.name.equals(requested, ignoreCase = true) }) return true
        val alias = MODEL_ALIASES[requested.lowercase(Locale.ROOT)] ?: return false
        return models.any { it.name.equals(alias, ignoreCase = true) }
    }


    private val MODEL_ALIASES = mapOf("qwen3:4b" to "qwen3:4b-q4_k_m")
}

/** Preserve the saved model in Settings when the PC's live model list is unavailable. */
internal object OllamaSavedModelDisplayPolicy {
    fun savedModelNotListed(savedModel: String?, models: List<OllamaModel>): String? =
        savedModel?.trim()?.takeIf { selected ->
            selected.isNotBlank() && models.none { it.name.equals(selected, ignoreCase = true) }
        }

    fun shouldExpandInstaller(models: List<OllamaModel>, savedModel: String?): Boolean =
        models.isEmpty() && savedModel.isNullOrBlank()
}

/** Make it explicit which installed PC model local chat will try to use. */
internal object OllamaLocalChatStatusPolicy {
    fun message(provider: AiProvider, models: List<OllamaModel>, selectedModel: String?): String? {
        if (provider != AiProvider.OLLAMA || models.isEmpty()) return null
        val selected = models.firstOrNull { it.name == selectedModel }
        return selected?.let { "Local chat is set to use ${it.name} on your PC." }
            ?: "Choose an installed model above to use local chat on your PC."
    }

    fun missingModelMessage(
        baseUrl: String,
        selectedModel: String?,
        installedModels: List<String> = emptyList(),
    ): String {
        val selected = selectedModel?.trim()?.takeIf(String::isNotBlank)
        val modelDetail = selected?.let { "did not list the saved model $it" }
            ?: "returned an empty model list"
        val installed = installedModels
            .filter(String::isNotBlank)
            .distinct()
            .take(6)
            .takeIf(List<String>::isNotEmpty)
            ?.joinToString(", ")
            ?.let { " The PC lists: $it." }
            .orEmpty()
        val preferred = if (selected != null && PreferredLocalModel.isPreferred(selected)) {
            " ${PreferredLocalModel.DISPLAY_NAME} (${PreferredLocalModel.TAG}) is the model Aura is configured to use. Install it on the PC from Aura's Setup screen, or choose a different installed model in Settings. Aura did not switch models on its own."
        } else {
            " Aura did not switch models on its own."
        }
        return "Aura reached Ollama at $baseUrl, but it $modelDetail.$installed$preferred On Windows, the default model folder is ${OllamaWindowsModelLocationGuidance.DEFAULT_PATH}. Open ${OllamaWindowsModelLocationGuidance.SETTINGS_LABEL} and select the folder that already contains your models, then tap Refresh. If you change that folder, ${OllamaWindowsModelLocationGuidance.SAFE_RESTART} before refreshing. For phone access, pair the phone with Aura on this PC and use Start local server on paired PC. Aura did not delete the model files."
    }
}

/** Explain an empty API model list without assuming the user's PC has no model files. */
internal object OllamaEmptyModelListMessagePolicy {
    fun modelSectionHint(): String =
        "No models are visible from this Ollama server yet. Follow the Model Location guidance above, then tap Refresh. If your models are already on the PC, don't download them again."

    fun message(
        usedLanFallback: Boolean = false,
        usedAlternateLocalPort: Boolean = false,
    ): String = buildString {
        if (usedAlternateLocalPort) {
            append("Aura reached Ollama on its alternate local port, but the server returned an empty model list. ")
        } else if (usedLanFallback) {
            append("The ADB tunnel wasn't available, but Aura connected to Ollama over Wi-Fi. ")
        } else {
            append("Aura reached Ollama on your PC, but the server returned an empty model list. ")
        }
        append("If you already downloaded models on Windows, open ${OllamaWindowsModelLocationGuidance.SETTINGS_LABEL} and choose the folder that contains them. ")
        append("The default is ${OllamaWindowsModelLocationGuidance.DEFAULT_PATH}. ${OllamaWindowsModelLocationGuidance.SAFE_RESTART}, then tap Refresh; ")
        append("${OllamaWindowsModelLocationGuidance.NO_SECOND_SERVER}. ")
        append("You can also download a model from this screen.")
    }
}

/** Keep the local-model endpoint aligned with the PC after a successful desktop pairing. */
internal object PairedPcOllamaAddressPolicy {
    fun updatedUrl(
        currentOllamaUrl: String,
        previousPcHost: String?,
        pairedPcHost: String,
    ): String? {
        val pairedHost = normalizePrivateIpv4(pairedPcHost) ?: return null
        val currentHost = hostOf(currentOllamaUrl) ?: return null
        val previousHost = previousPcHost?.let(::normalizePrivateIpv4)
        val shippedDefaultHosts = setOfNotNull(
            hostOf(OllamaPhysicalDeviceAddressRecoveryPolicy.DEFAULT_LAN_OLLAMA_URL),
            hostOf(OllamaPhysicalDeviceAddressRecoveryPolicy.LEGACY_DEFAULT_LAN_OLLAMA_URL),
        )
        if (currentHost != previousHost && currentHost !in shippedDefaultHosts) return null

        return when (val validation = OllamaEndpointPolicy.validate("http://$pairedHost:$AURA_OLLAMA_PORT")) {
            is OllamaEndpointValidation.Valid -> validation.baseUrl
            is OllamaEndpointValidation.Invalid -> null
        }
    }

    private fun normalizePrivateIpv4(rawHost: String): String? {
        val host = rawHost.trim().lowercase(Locale.ROOT)
        if (host.split('.').size != 4 || !VirtualDjHost.isAllowed(host)) return null
        return host
    }

    private fun hostOf(rawUrl: String): String? = runCatching {
        URI(rawUrl.trim()).host?.trim('[', ']')?.lowercase(Locale.ROOT)
    }.getOrNull()

    private const val AURA_OLLAMA_PORT = 11435
}

/**
 * A saved ADB tunnel can outlive its adb reverse mapping. If that route fails,
 * permit one recovery attempt through the last known PC Wi-Fi address.
 */
internal object OllamaLanFallbackPolicy {
    fun fallbackUrl(currentUrl: String, lastLanUrl: String, adbTunnelEnabled: Boolean): String? {
        if (!adbTunnelEnabled || !currentUrl.isLoopbackOllamaUrl()) return null
        val fallback = lastLanUrl.trim()
        if (fallback.isBlank() || fallback == currentUrl.trim() || fallback.isLoopbackOllamaUrl()) return null
        return fallback
    }

    /** A failed tunnel can be replaced by a reachable PC before its first model is installed. */
    fun shouldPersistFallback(currentRouteFailed: Boolean, fallbackModelCount: Int): Boolean =
        currentRouteFailed || fallbackModelCount > 0

    private fun String.isLoopbackOllamaUrl(): Boolean = runCatching {
        val candidate = if (contains("://")) this else "http://$this"
        URI(candidate).host?.trim('[', ']')?.lowercase() in setOf("localhost", "127.0.0.1", "::1")
    }.getOrDefault(false)
}

/** Use Aura's ADB reverse tunnel when a private PC Wi-Fi route cannot be reached. */
internal object OllamaAdbTunnelFallbackPolicy {
    const val TUNNEL_URL = "http://127.0.0.1:11436"

    fun fallbackUrl(currentUrl: String, adbTunnelEnabled: Boolean): String? {
        if (adbTunnelEnabled) return null
        val uri = runCatching { URI(currentUrl.trim()) }.getOrNull() ?: return null
        val host = uri.host?.trim('[', ']') ?: return null
        if (uri.scheme?.equals("http", ignoreCase = true) != true ||
            uri.rawUserInfo != null || !uri.rawQuery.isNullOrEmpty() || !uri.rawFragment.isNullOrEmpty() ||
            (!uri.rawPath.isNullOrEmpty() && uri.rawPath != "/") || !host.isPrivateIpv4()
        ) return null
        return TUNNEL_URL
    }

    fun shouldPersistFallback(currentRouteFailed: Boolean, fallbackModelCount: Int): Boolean =
        currentRouteFailed || fallbackModelCount > 0

    private fun String.isPrivateIpv4(): Boolean {
        val octets = split('.')
        if (octets.size != 4 || octets.any { it.isEmpty() || it.length > 3 || it.any { char -> !char.isDigit() } }) return false
        val values = octets.map { it.toIntOrNull()?.takeIf { part -> part in 0..255 } ?: return false }
        return values[0] == 10 ||
            (values[0] == 192 && values[1] == 168) ||
            (values[0] == 172 && values[1] in 16..31)
    }
}

/** Prevent a slower, older settings request from overwriting newer results. */
internal class OllamaSettingsRequestTracker {
    private var generation = 0L

    fun begin(): Long = ++generation

    fun invalidate() {
        generation++
    }

    fun isCurrent(request: Long): Boolean = request == generation
}

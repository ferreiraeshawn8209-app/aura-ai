package com.aura.ai.data.remote.ollama

import java.net.URI

sealed interface OllamaEndpointValidation {
    data class Valid(val baseUrl: String) : OllamaEndpointValidation
    data class Invalid(val message: String) : OllamaEndpointValidation
}

/** Validates the Ollama server root before Aura saves or contacts it. */
object OllamaEndpointPolicy {
    fun validate(
        rawValue: String,
        isAndroidEmulator: Boolean = false,
        allowLoopbackForAdbTunnel: Boolean = false,
    ): OllamaEndpointValidation {
        val input = rawValue.trim()
        if (input.isBlank()) {
            return OllamaEndpointValidation.Invalid("Enter the PC's Ollama address, including port 11434.")
        }

        val candidate = if (input.contains("://")) input else "http://$input"
        val uri = try {
            URI(candidate)
        } catch (_: Exception) {
            return OllamaEndpointValidation.Invalid("That address is not valid. Use a server address like http://192.168.1.20:11434.")
        }

        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return OllamaEndpointValidation.Invalid("Use an http:// or https:// Ollama address.")
        }
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) {
            return OllamaEndpointValidation.Invalid("Enter only the Ollama server address; remove any username, query, or fragment.")
        }
        val host = uri.host?.trim('[', ']')?.lowercase()
        if (host.isNullOrBlank()) {
            return OllamaEndpointValidation.Invalid("That address has no valid host. Enter the PC's Wi-Fi IP address.")
        }
        if (host == "0.0.0.0" || host == "::" || host == "0:0:0:0:0:0:0:0") {
            return OllamaEndpointValidation.Invalid(
                "0.0.0.0 is an Ollama listen address, not a phone destination. Enter the PC's Wi-Fi IP address instead.",
            )
        }
        if (host == "localhost" || host == "127.0.0.1" || host == "::1") {
            if (allowLoopbackForAdbTunnel && scheme == "http") {
                val normalized = if (uri.port == -1) {
                    "$scheme://${uri.rawAuthority}:11434"
                } else {
                    candidate
                }
                return OllamaEndpointValidation.Valid(normalized.trimEnd('/'))
            }
            return OllamaEndpointValidation.Invalid(
                "On a phone, localhost points back to this device. Enter the PC's Wi-Fi IP, or turn on Use ADB tunnel after setting up the tunnel on the PC.",
            )
        }
        if (host == "10.0.2.2" && !isAndroidEmulator) {
            return OllamaEndpointValidation.Invalid(
                "10.0.2.2 only works in an Android emulator. On a physical phone, enter the PC's Wi-Fi IP address.",
            )
        }
        // Ollama has no sign-in of its own, so Aura only ever sends inference to a private
        // address: the PC's Wi-Fi IPv4 or its Tailscale 100.64/10 address. A public host would be
        // an unauthenticated inference endpoint on the internet, which this app refuses to use.
        val emulatorHost = isAndroidEmulator && host == "10.0.2.2"
        if (!emulatorHost && !PrivateNetworkAddressPolicy.isPrivateIpv4(host)) {
            return OllamaEndpointValidation.Invalid(
                "Enter the PC's private Wi-Fi or Tailscale IPv4 address. Aura will not connect to a public Ollama server, because that server has no sign-in.",
            )
        }
        if (uri.port == 0 || uri.port > 65535) {
            return OllamaEndpointValidation.Invalid("The port must be between 1 and 65535.")
        }
        if (!uri.rawPath.isNullOrBlank() && uri.rawPath != "/") {
            return OllamaEndpointValidation.Invalid("Enter the Ollama server root only; Aura adds /api itself.")
        }

        val normalized = if (uri.port == -1 && scheme == "http") {
            "$scheme://${uri.rawAuthority}:11434"
        } else {
            candidate
        }
        return OllamaEndpointValidation.Valid(normalized.trimEnd('/'))
    }
}

/** Recover obsolete emulator, wildcard, or device-loopback URLs saved by older phone setups. */
internal object OllamaPhysicalDeviceAddressRecoveryPolicy {
    data class Recovery(
        val baseUrl: String,
        val useAdbTunnel: Boolean,
        val rememberedLanUrl: String,
    )

    fun recover(
        rawCurrentUrl: String,
        lastLanBaseUrl: String?,
        isAndroidEmulator: Boolean,
        adbTunnelEnabled: Boolean = false,
    ): Recovery? {
        if (isAndroidEmulator || !rawCurrentUrl.hasUnusablePhysicalDeviceHost(allowLoopback = adbTunnelEnabled)) return null

        val rememberedLan = lastLanBaseUrl
            ?.takeIf { it.isNotBlank() && !it.hasUnusablePhysicalDeviceHost(allowLoopback = false) }
            ?.let { raw ->
                (OllamaEndpointPolicy.validate(raw) as? OllamaEndpointValidation.Valid)?.baseUrl
            }
        return if (rememberedLan != null) {
            Recovery(rememberedLan, useAdbTunnel = false, rememberedLanUrl = rememberedLan)
        } else {
            // A stale emulator/wildcard address is not consent to use an ADB tunnel.
            // Physical phones should recover to the configured PC LAN endpoint; a
            // tunnel remains active only when the user explicitly saved loopback.
            Recovery(DEFAULT_LAN_OLLAMA_URL, useAdbTunnel = false, rememberedLanUrl = "")
        }
    }

    private fun String.hasUnusablePhysicalDeviceHost(allowLoopback: Boolean): Boolean {
        val candidate = if (contains("://")) this else "http://$this"
        return runCatching {
            val host = URI(candidate).host?.trim('[', ']')?.lowercase() ?: return@runCatching true
            host in unusableHosts || (!allowLoopback && host in loopbackHosts)
        }
            .getOrDefault(false)
    }

    const val ADB_TUNNEL_URL = "http://127.0.0.1:11436"
    const val DEFAULT_LAN_OLLAMA_URL = "http://192.168.8.18:11435"
    const val LEGACY_DEFAULT_LAN_OLLAMA_URL = "http://192.168.8.16:11435"
    private val unusableHosts = setOf("10.0.2.2", "0.0.0.0", "::", "0:0:0:0:0:0:0:0")
    private val loopbackHosts = setOf("localhost", "127.0.0.1", "::1")
}

/** Try the other supported Ollama port on a private LAN host when the preferred port is unavailable. */
internal object OllamaLocalPortFallbackPolicy {
    fun fallbackUrl(currentUrl: String): String? {
        val uri = runCatching { URI(currentUrl.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.trim('[', ']') ?: return null
        val alternatePort = when (uri.port) {
            DEFAULT_OLLAMA_PORT -> AURA_OLLAMA_PORT
            AURA_OLLAMA_PORT -> DEFAULT_OLLAMA_PORT
            else -> return null
        }
        if (scheme != "http" || uri.rawUserInfo != null ||
            !uri.rawQuery.isNullOrEmpty() || !uri.rawFragment.isNullOrEmpty() ||
            (!uri.rawPath.isNullOrEmpty() && uri.rawPath != "/") || !host.isPrivateIpv4()
        ) return null
        return runCatching { URI(scheme, null, host, alternatePort, null, null, null).toASCIIString() }.getOrNull()
    }

    /** Persist an alternate port when the requested route failed, even if it has no models yet. */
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

    private const val DEFAULT_OLLAMA_PORT = 11434
    private const val AURA_OLLAMA_PORT = 11435
}

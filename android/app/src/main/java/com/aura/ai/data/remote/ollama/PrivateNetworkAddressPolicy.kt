package com.aura.ai.data.remote.ollama

/**
 * Recognizes IPv4 hosts that only a private network can reach.
 *
 * Used to decide whether a saved Ollama address is a PC on the user's own network
 * (so alternate-port and ADB-tunnel recovery is safe) rather than a public host.
 * Tailscale hands out `100.64.0.0/10` addresses, so a remote phone on the tailnet
 * keeps that recovery path instead of being treated as a public destination.
 */
object PrivateNetworkAddressPolicy {
    fun isPrivateIpv4(host: String): Boolean {
        val octets = host.split('.')
        if (octets.size != 4) return false
        val values = octets.map { part ->
            if (part.isEmpty() || part.length > 3 || part.any { char -> !char.isDigit() }) return false
            part.toIntOrNull()?.takeIf { value -> value in 0..255 } ?: return false
        }
        return when {
            values[0] == 10 -> true
            values[0] == 192 && values[1] == 168 -> true
            values[0] == 172 && values[1] in 16..31 -> true
            values[0] == 100 && values[1] in 64..127 -> true
            else -> false
        }
    }
}

package com.aura.ai.data.remote

import com.aura.ai.agent.ProviderRoute
import com.aura.ai.data.remote.ollama.OllamaError
import com.aura.ai.data.settings.AiProvider

/** Briefly skips an unreachable local model so configured cloud fallback stays responsive. */
internal class ProviderFailureCooldown(
    private val nowMs: () -> Long = { System.nanoTime() / NANOS_PER_MILLISECOND },
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
) {
    private val unavailableUntilMs = mutableMapOf<ProviderRoute, Long>()

    @Synchronized
    fun selectRoutes(routes: List<ProviderRoute>, automaticFallback: Boolean): ProviderRouteSelection {
        if (!automaticFallback || routes.size < 2) return ProviderRouteSelection(routes, emptyList())

        val now = nowMs()
        val skipped = routes.filter { route ->
            val unavailableUntil = unavailableUntilMs[route] ?: return@filter false
            if (now >= unavailableUntil) {
                unavailableUntilMs.remove(route)
                false
            } else {
                true
            }
        }
        if (skipped.isEmpty()) return ProviderRouteSelection(routes, emptyList())

        val available = routes - skipped.toSet()
        return if (available.isEmpty()) {
            ProviderRouteSelection(routes, emptyList())
        } else {
            ProviderRouteSelection(available, skipped)
        }
    }

    @Synchronized
    fun recordFailure(route: ProviderRoute, error: OllamaError) {
        if (route.provider != AiProvider.OLLAMA) return
        if (error !is OllamaError.Unreachable &&
            error !is OllamaError.ConnectionTimeout &&
            error !is OllamaError.Timeout
        ) return

        unavailableUntilMs[route] = nowMs() + cooldownMs
    }

    @Synchronized
    fun recordSuccess(route: ProviderRoute) {
        unavailableUntilMs.remove(route)
    }

    internal companion object {
        const val COOLDOWN_MESSAGE = "Local Ollama failed recently; pausing retries briefly."
        const val DEFAULT_COOLDOWN_MS = 30_000L
        private const val NANOS_PER_MILLISECOND = 1_000_000L
    }
}

internal data class ProviderRouteSelection(
    val routes: List<ProviderRoute>,
    val skippedRoutes: List<ProviderRoute>,
)

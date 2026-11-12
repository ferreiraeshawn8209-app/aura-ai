package com.aura.ai.dj.remote

import com.aura.ai.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class VirtualDjAction(val id: String) {
    START_AUTOMIX("start_automix"),
    STOP_AUTOMIX("stop_automix"),
    SKIP_TRACK("skip_track"),
    PAUSE("pause"),
    RESUME("resume"),
    MIX_NOW("mix_now"),
    QUEUE_SELECTED_TRACKS("queue_selected_tracks"),
}

@Singleton
class VirtualDjClient @Inject constructor(
    private val settings: SettingsRepository,
    private val client: OkHttpClient,
) {
    suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (base, password) = connection()
            val clock = request(base, password, "query", "get_clock")
            require(clock.isNotBlank()) { "VirtualDJ responded without a clock value. Check that Network Control is enabled." }
            "Connected to VirtualDJ at ${base.host}:${base.port}. Server clock: $clock"
        }
    }

    suspend fun perform(action: VirtualDjAction): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (base, password) = connection()
            when (action) {
                VirtualDjAction.START_AUTOMIX -> {
                    if (queryBoolean(base, password, "automix")) "VirtualDJ Automix is already running."
                    else {
                        execute(base, password, "automix")
                        require(queryBoolean(base, password, "automix")) { "VirtualDJ did not start Automix. Add tracks to its Automix list and try again." }
                        "Started VirtualDJ Automix using the PC's Automix list."
                    }
                }
                VirtualDjAction.STOP_AUTOMIX -> {
                    if (!queryBoolean(base, password, "automix")) "VirtualDJ Automix is already stopped."
                    else {
                        execute(base, password, "automix")
                        require(!queryBoolean(base, password, "automix")) { "VirtualDJ did not stop Automix." }
                        "Stopped VirtualDJ Automix."
                    }
                }
                VirtualDjAction.SKIP_TRACK -> {
                    require(queryBoolean(base, password, "automix")) { "Start VirtualDJ Automix before skipping to its next queued track." }
                    execute(base, password, "automix_skip")
                    "Asked VirtualDJ Automix to skip to its next queued track."
                }
                VirtualDjAction.PAUSE, VirtualDjAction.RESUME -> {
                    val wantsPlaying = action == VirtualDjAction.RESUME
                    val playing = queryBoolean(base, password, "play")
                    if (playing == wantsPlaying) {
                        if (playing) "VirtualDJ is already playing." else "VirtualDJ is already paused."
                    } else {
                        execute(base, password, if (wantsPlaying) "play" else "pause")
                        require(queryBoolean(base, password, "play") == wantsPlaying) {
                            if (wantsPlaying) "VirtualDJ did not resume playback." else "VirtualDJ did not pause playback."
                        }
                        if (wantsPlaying) "Resumed VirtualDJ playback." else "Paused VirtualDJ playback."
                    }
                }
                VirtualDjAction.MIX_NOW -> {
                    val automixActive = queryBoolean(base, password, "automix")
                    val script = VirtualDjScriptPolicy.mixNow(automixActive)
                    execute(base, password, script)
                    if (automixActive) {
                        "Asked VirtualDJ Automix to mix to its next track."
                    } else {
                        "Asked VirtualDJ to crossfade to the other loaded deck."
                    }
                }
                VirtualDjAction.QUEUE_SELECTED_TRACKS -> {
                    execute(base, password, "automix_add_next")
                    "Sent the selected VirtualDJ browser tracks to the Automix list. Check its list to confirm they were added."
                }
            }
        }
    }

    private suspend fun connection(): Pair<HttpUrl, String?> {
        val config = settings.settings.first()
        val host = config.virtualDjHost.trim()
        require(VirtualDjHost.isAllowed(host)) {
            "Enter the PC's private Wi-Fi IPv4 address or its .local hostname in More > DJ Auto-Pilot. Do not use localhost."
        }
        val port = config.virtualDjPort
        require(port in 1..65535) { "Enter a valid VirtualDJ Network Control port." }
        val base = "http://$host:$port/".toHttpUrl()
        val password = settings.virtualDjPassword()?.takeIf(String::isNotBlank)
        return base to password
    }

    private suspend fun queryBoolean(base: HttpUrl, password: String?, script: String): Boolean {
        val value = request(base, password, "query", script).trim()
        return when {
            value.equals("true", ignoreCase = true) -> true
            value.equals("false", ignoreCase = true) -> false
            else -> error("VirtualDJ returned an unexpected state for '$script'. Check the Network Control plugin version.")
        }
    }

    private suspend fun execute(base: HttpUrl, password: String?, script: String) {
        val result = request(base, password, "execute", script).trim()
        if (result.equals("false", ignoreCase = true)) error("VirtualDJ rejected the requested action '$script'.")
    }

    private suspend fun request(base: HttpUrl, password: String?, endpoint: String, script: String): String = withContext(Dispatchers.IO) {
        val url = base.newBuilder().addPathSegment(endpoint).build()
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "text/plain")
            .post(script.toRequestBody("text/plain; charset=utf-8".toMediaType()))
        password?.let { builder.header("Authorization", "Bearer $it") }
        val fastClient = client.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
        fastClient.newCall(builder.build()).execute().use { response ->
            if (response.code == 401 || response.code == 403) error("VirtualDJ Network Control rejected the password or is not authorized for this license.")
            if (response.code == 404) error("VirtualDJ Network Control was not found. Install and enable the plugin on the PC.")
            if (!response.isSuccessful) error("VirtualDJ Network Control returned HTTP ${response.code}.")
            response.body?.string()?.take(MAX_RESPONSE_LENGTH)?.trim().orEmpty()
        }
    }

    private companion object {
        const val MAX_RESPONSE_LENGTH = 1_000
    }
}

internal object VirtualDjScriptPolicy {
    fun mixNow(automixActive: Boolean): String = if (automixActive) "automix_skip" else "mix_now"
}

internal object VirtualDjHost {
    fun isAllowed(host: String): Boolean {
        if (host.endsWith(".local", ignoreCase = true)) {
            return host.length <= 253 && host.split('.').all { label ->
                label.isNotBlank() && label.length <= 63 && label.matches(Regex("[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?"))
            }
        }
        val octets = host.split('.')
        if (octets.size != 4 || octets.any { it.isEmpty() || it.length > 3 || it.any { ch -> !ch.isDigit() } }) return false
        val ip = octets.map { it.toIntOrNull()?.takeIf { value -> value in 0..255 } ?: return false }
        return ip[0] == 10 ||
            (ip[0] == 172 && ip[1] in 16..31) ||
            (ip[0] == 192 && ip[1] == 168) ||
            (ip[0] == 169 && ip[1] == 254)
    }
}

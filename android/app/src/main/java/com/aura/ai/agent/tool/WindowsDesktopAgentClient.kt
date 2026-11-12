package com.aura.ai.agent.tool

import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.dj.remote.VirtualDjHost
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class LocalOllamaHelperStartResult(
    val url: String,
    val alreadyRunning: Boolean,
    val ready: Boolean,
)

@Singleton
class WindowsDesktopAgentClient @Inject constructor(
    private val settings: SettingsRepository,
    private val client: OkHttpClient,
) {
    suspend fun testConnection(host: String, port: Int, token: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = Json.parseToJsonElement(requestText(host, port, token, null)).jsonObject
            val appCount = payload.requireArray("apps", "connection-test").size
            val windowCount = payload.requireArray("windows", "connection-test").size
            val savedOllamaModels = payload["savedOllamaModels"]?.jsonArray?.mapNotNull { model ->
                model.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotBlank)
            }
            WindowsDesktopAgentConnectionSummary.format(appCount, windowCount, savedOllamaModels)
        }
    }

    suspend fun startLocalOllamaHelper(host: String, port: Int, token: String): Result<LocalOllamaHelperStartResult> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = request(
                host = host,
                port = port,
                token = token,
                body = buildJsonObject { put("action", "start_ollama_helper") },
                readTimeoutSeconds = 35,
            )
            val helperHost = payload.string("host")
            val helperPort = payload["port"]?.jsonPrimitive?.intOrNull ?: -1
            require(isPrivateIpv4(helperHost) && helperPort == PHONE_OLLAMA_PORT) {
                "The PC returned an invalid local Ollama address. Reconnect to the PC and try again."
            }
            LocalOllamaHelperStartResult(
                url = "http://$helperHost:$helperPort",
                alreadyRunning = payload["alreadyRunning"]?.jsonPrimitive?.booleanOrNull ?: false,
                ready = payload["ready"]?.jsonPrimitive?.booleanOrNull ?: false,
            )
        }
    }

    suspend fun perform(action: String, appName: String? = null, windowTitle: String? = null): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val config = settings.settings.first()
            val host = config.windowsAgentHost.trim()
            val token = settings.windowsAgentToken()?.trim().orEmpty()
            val body = buildJsonObject {
                put("action", action)
                when (action) {
                    "open_app" -> put("appName", appName ?: error("Provide the app name to open."))
                    "focus_window", "inspect_window" -> put("windowTitle", windowTitle ?: error("Provide the window title."))
                    "list_apps", "list_windows" -> Unit
                    else -> error("Choose list_apps, list_windows, open_app, focus_window, or inspect_window.")
                }
            }
            val payload = request(host, config.windowsAgentPort, token, if (action == "list_apps" || action == "list_windows") null else body)
            when (action) {
                "list_apps" -> "Apps on the PC:\n${payload.requireArray("apps", "app-list").asStringLines()}"
                "list_windows" -> "Open PC windows:\n${payload.requireArray("windows", "window-list").asLines { item ->
                    val title = item.string("title")
                    val app = item.string("processName")
                    if (app.isBlank()) title else "$title ($app)"
                }}"
                "open_app" -> {
                    val opened = payload.string("opened").takeIf(String::isNotBlank)
                        ?: error("The PC did not confirm that it opened ${appName ?: "the app"}.")
                    "Opened $opened on the PC."
                }
                "focus_window" -> {
                    val focused = payload.string("focused").takeIf(String::isNotBlank)
                        ?: error("The PC did not confirm that it focused ${windowTitle ?: "the window"}.")
                    "Brought $focused to the front."
                }
                "inspect_window" -> {
                    val title = payload.string("title").takeIf(String::isNotBlank)
                        ?: error("The PC did not confirm which window it inspected.")
                    val controls = payload.requireArray("controls", "window-inspection")
                    val details = "$title controls:\n${controls.asLines { item ->
                        "${item.string("type")}: ${item.string("name")}"
                    }}"
                    listOf(details, payload.string("note").takeIf(String::isNotBlank))
                        .filterNotNull()
                        .joinToString("\n")
                }
                else -> error("That desktop action is not available.")
            }
        }
    }

    private fun request(
        host: String,
        port: Int,
        token: String,
        body: JsonObject?,
        readTimeoutSeconds: Long = 15,
    ): JsonObject = Json.parseToJsonElement(requestText(host, port, token, body, readTimeoutSeconds)).jsonObject

    private fun requestText(
        host: String,
        port: Int,
        token: String,
        body: JsonObject?,
        readTimeoutSeconds: Long = 15,
    ): String {
        require(isPrivateIpv4(host)) {
            "Enter the PC's private Wi-Fi IPv4 address in Settings. Do not use localhost or a public address."
        }
        require(port in 1..65535) { "Enter a valid Windows agent port." }
        require(token.length in 32..128 && token.none { it == '\r' || it == '\n' }) {
            "Enter the pairing code shown in Aura on the PC."
        }
        val endpoint = runCatching { "http://$host:$port/api/windows-control".toHttpUrl() }
            .getOrElse { error("Enter a valid private PC address and port.") }
        val requestBuilder = Request.Builder()
            .url(endpoint)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
        if (body == null) {
            requestBuilder.get()
        } else {
            requestBuilder.post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        }
        val fastClient = client.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
            .callTimeout(readTimeoutSeconds + 5, TimeUnit.SECONDS)
            .build()
        fastClient.newCall(requestBuilder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty().take(MAX_RESPONSE_CHARS)
            val errorMessage = runCatching {
                Json.parseToJsonElement(text).jsonObject.string("error")
            }.getOrDefault("")
            if (response.code == 403) error("The PC rejected this pairing code. Re-pair the phone from Aura on the PC.")
            if (response.code == 404) error(errorMessage.ifBlank { "Aura could not find that app or window." })
            if (response.code == 409) error(errorMessage.ifBlank { "More than one app or window matches. Use its full name." })
            if (!response.isSuccessful) error(errorMessage.ifBlank { "The Windows agent returned HTTP ${response.code}." })
            return text
        }
    }

    private fun JsonObject.string(key: String): String = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

    private fun JsonObject.requireArray(key: String, description: String): JsonArray =
        this[key] as? JsonArray ?: error("The PC returned an invalid $description response.")

    private inline fun JsonArray?.asLines(transform: (JsonObject) -> String): String {
        if (this == null || isEmpty()) return "(none found)"
        return mapNotNull { item -> runCatching { transform(item.jsonObject) }.getOrNull() }.joinToString("\n")
    }

    private fun JsonArray?.asStringLines(): String = this
        ?.mapNotNull { item -> runCatching { item.jsonPrimitive.contentOrNull }.getOrNull()?.takeIf(String::isNotBlank) }
        ?.takeIf(List<String>::isNotEmpty)
        ?.joinToString("\n")
        ?: "(none found)"

    private companion object {
        const val MAX_RESPONSE_CHARS = 40_000
        const val PHONE_OLLAMA_PORT = 11435
    }
}

internal object WindowsDesktopAgentConnectionSummary {
    fun format(appCount: Int, windowCount: Int, savedOllamaModels: List<String>?): String = buildString {
        append("Connected to Aura on this PC. Found $appCount Start-menu apps and $windowCount open windows.")
        when {
            savedOllamaModels == null -> append(" Saved-model status isn't available from this PC app version yet.")
            savedOllamaModels.isEmpty() -> append(" No saved Ollama model files were found in the PC's configured model folder.")
            else -> append(" Saved Ollama model files: ${savedOllamaModels.joinToString(", ")}. These files are on the PC but are not exposed to the phone yet. Use Start local server on paired PC in Ollama settings to connect.")
        }
    }
}

private fun isPrivateIpv4(host: String): Boolean {
    val octets = host.split('.')
    if (octets.size != 4 || octets.any { it.isEmpty() || it.length > 3 || it.any { char -> !char.isDigit() } }) return false
    val ip = octets.map { it.toIntOrNull()?.takeIf { value -> value in 0..255 } ?: return false }
    return ip[0] == 10 || (ip[0] == 172 && ip[1] in 16..31) || (ip[0] == 192 && ip[1] == 168)
}

@Singleton
class ControlWindowsDesktopTool @Inject constructor(
    private val desktop: WindowsDesktopAgentClient,
) : Tool {
    override val name = "control_windows_desktop"
    override val description = "Use the user's paired Windows PC over the same private Wi-Fi network. Actions: list_apps, list_windows, open_app, focus_window, inspect_window. This tool cannot click controls, type text, run commands, or read field contents."
    override val parameters = mapOf(
        "action" to "list_apps, list_windows, open_app, focus_window, or inspect_window",
        "app_name" to "Exact or distinctive Start-menu app name, required for open_app",
        "window_title" to "Exact or distinctive open window title, required for focus_window and inspect_window",
    )

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val action = args["action"]?.trim()?.lowercase()
            ?: return ToolResult(false, "", "Specify a Windows desktop action.")
        if (action !in setOf("list_apps", "list_windows", "open_app", "focus_window", "inspect_window")) {
            return ToolResult(false, "", "Choose list_apps, list_windows, open_app, focus_window, or inspect_window.")
        }
        return desktop.perform(action, args["app_name"], args["window_title"]).fold(
            onSuccess = { ToolResult(true, it) },
            onFailure = { error -> ToolResult(false, "", error.message ?: "Aura could not control the paired Windows PC.") },
        )
    }
}

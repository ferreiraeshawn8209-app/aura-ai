package com.aura.ai.builder

import android.content.Context
import android.net.Uri
import com.aura.ai.data.remote.ProviderChatRouter
import com.aura.ai.data.remote.ollama.OllamaRepository
import com.aura.ai.data.remote.ollama.OllamaResult
import com.aura.ai.data.settings.AiProvider
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class BuiltWebApp(
    val fileName: String,
    val html: String,
    val createdAt: Long,
)

data class AppBuilderBackendStatus(
    val provider: String,
    val model: String,
    val endpoint: String?,
    val ready: Boolean,
    val detail: String,
    val isLocal: Boolean,
)

@Singleton
class AppBuilderRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val chatRouter: ProviderChatRouter,
    private val settings: SettingsRepository,
    private val ollama: OllamaRepository,
) {
    suspend fun backendStatus(): AppBuilderBackendStatus = withContext(Dispatchers.IO) {
        val config = settings.settings.first()
        when (config.aiProvider) {
            AiProvider.OLLAMA -> {
                val model = config.selectedModel?.trim().orEmpty().ifBlank { T1000Settings.DEFAULT_OLLAMA_MODEL }
                when (val result = ollama.listModels(config.ollamaBaseUrl)) {
                    is OllamaResult.Success -> {
                        val installed = result.value.any { it.name.equals(model, ignoreCase = true) }
                        AppBuilderBackendStatus(
                            provider = "Local Ollama",
                            model = model,
                            endpoint = config.ollamaBaseUrl,
                            ready = installed,
                            detail = if (installed) "Connected to the local Ollama model." else "Ollama is reachable, but $model is not in its installed model list.",
                            isLocal = true,
                        )
                    }
                    is OllamaResult.Failure -> AppBuilderBackendStatus(
                        provider = "Local Ollama",
                        model = model,
                        endpoint = config.ollamaBaseUrl,
                        ready = false,
                        detail = result.error.message,
                        isLocal = true,
                    )
                }
            }
            AiProvider.OLLAMA_CLOUD -> AppBuilderBackendStatus(
                provider = "Ollama Cloud",
                model = config.ollamaCloudModel,
                endpoint = "https://ollama.com/api/chat",
                ready = settings.hasOllamaCloudApiKey(),
                detail = if (settings.hasOllamaCloudApiKey()) "Cloud inference selected; provider usage charges may apply." else "Ollama Cloud is selected but no cloud key is configured.",
                isLocal = false,
            )
            AiProvider.OPENAI_COMPATIBLE -> AppBuilderBackendStatus(
                provider = "Configured cloud provider",
                model = config.cloudModel.ifBlank { "No model selected" },
                endpoint = config.cloudBaseUrl,
                ready = settings.hasCloudApiKey() && config.cloudModel.isNotBlank(),
                detail = if (settings.hasCloudApiKey() && config.cloudModel.isNotBlank()) "Cloud inference selected; provider usage charges may apply." else "Cloud provider needs a model and API key.",
                isLocal = false,
            )
        }
    }

    suspend fun generate(prompt: String): Result<BuiltWebApp> = withContext(Dispatchers.IO) {
        runCatching {
            require(prompt.isNotBlank()) { "Describe the app you want to build." }
            val config = settings.settings.first()
            val buildConfig = AppBuilderProviderPolicy.forBuild(config)
            val systemPrompt = """
                You are Aura's app builder. Create a polished, usable, mobile-first web app from the user's request.
                Return only one complete standalone HTML document, with inline CSS and JavaScript, and no Markdown fences.
                Include a viewport meta tag, semantic accessible controls, and working client-side interactions.
                Keep all data local in the page. Do not include network requests, external scripts, remote fonts, analytics,
                credentials, or requests for personal or financial data. Use sensible sample content only when needed.
                Avoid claiming the app saves or syncs data beyond this preview. The result runs inside Aura's isolated preview.
            """.trimIndent()
            val messages = listOf("system" to systemPrompt, "user" to prompt.trim())
            val output = chatRouter.complete(
                config = buildConfig,
                messages = messages,
                temperature = config.temperature / 100.0,
                timeoutSeconds = config.requestTimeoutSeconds,
                // Bound a single local build to a useful prototype-sized answer.
                // Leaving Ollama's num_predict unset lets a large request run for
                // several minutes before the user's configured timeout is reached.
                maxOutputTokens = AppBuilderGenerationPolicy.MAX_OUTPUT_TOKENS,
                maxOutputCharacters = MAX_HTML_CHARS,
            ).text
            val html = cleanHtml(output)
            require(html.contains("<html", ignoreCase = true) || html.contains("<!doctype html", ignoreCase = true)) {
                "The model did not return a complete HTML app. Try again with a simpler request."
            }
            val createdAt = System.currentTimeMillis()
            val fileName = "aura-app-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date(createdAt))}.html"
            val directory = File(context.filesDir, APPS_DIRECTORY).apply { mkdirs() }
            File(directory, fileName).writeText(html, Charsets.UTF_8)
            BuiltWebApp(fileName, html, createdAt)
        }
    }

    suspend fun latest(): BuiltWebApp? = withContext(Dispatchers.IO) {
        runCatching {
            File(context.filesDir, APPS_DIRECTORY).listFiles()
                .orEmpty()
                .filter { it.isFile && it.extension.equals("html", ignoreCase = true) }
                .maxByOrNull(File::lastModified)
                ?.let { BuiltWebApp(it.name, it.readText(Charsets.UTF_8), it.lastModified()) }
        }.getOrNull()
    }

    suspend fun export(app: BuiltWebApp, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(app.html) }
                ?: error("Could not create the selected file.")
        }
    }

    private fun cleanHtml(raw: String): String {
        val trimmed = raw.trim()
        val withoutOpenFence = trimmed.replace(Regex("^```(?:html)?\\s*", RegexOption.IGNORE_CASE), "")
        return withoutOpenFence.replace(Regex("\\s*```$"), "").trim()
    }

    private companion object {
        const val APPS_DIRECTORY = "built_apps"
        const val MAX_HTML_CHARS = AppBuilderGenerationPolicy.MAX_OUTPUT_CHARACTERS
    }
}

/** Building with local Ollama must not silently spend credits by falling back to a hosted provider. */
internal object AppBuilderProviderPolicy {
    fun forBuild(config: T1000Settings): T1000Settings =
        if (config.aiProvider == AiProvider.OLLAMA) config.copy(automaticProviderFallback = false) else config
}

/** Keeps local app generation bounded so oversized requests fail promptly and predictably. */
internal object AppBuilderGenerationPolicy {
    const val MAX_OUTPUT_TOKENS = 3_072
    const val MAX_OUTPUT_CHARACTERS = 60_000
}

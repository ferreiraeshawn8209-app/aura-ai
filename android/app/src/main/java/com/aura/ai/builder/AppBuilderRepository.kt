package com.aura.ai.builder

import android.content.Context
import android.net.Uri
import com.aura.ai.data.remote.ProviderChatRouter
import com.aura.ai.data.settings.SettingsRepository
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

@Singleton
class AppBuilderRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val chatRouter: ProviderChatRouter,
    private val settings: SettingsRepository,
) {
    suspend fun generate(prompt: String): Result<BuiltWebApp> = withContext(Dispatchers.IO) {
        runCatching {
            require(prompt.isNotBlank()) { "Describe the app you want to build." }
            val config = settings.settings.first()
            val systemPrompt = """
                You are T1000's app builder. Create a polished, usable, mobile-first web app from the user's request.
                Return only one complete standalone HTML document, with inline CSS and JavaScript, and no Markdown fences.
                Include a viewport meta tag, semantic accessible controls, and working client-side interactions.
                Keep all data local in the page. Do not include network requests, external scripts, remote fonts, analytics,
                credentials, or requests for personal or financial data. Use sensible sample content only when needed.
                Avoid claiming the app saves or syncs data beyond this preview. The result runs inside T1000's isolated preview.
            """.trimIndent()
            val messages = listOf("system" to systemPrompt, "user" to prompt.trim())
            val output = chatRouter.complete(
                config = config,
                messages = messages,
                temperature = config.temperature / 100.0,
                timeoutSeconds = config.requestTimeoutSeconds,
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
        const val MAX_HTML_CHARS = 350_000
    }
}

package com.aura.ai.data.remote.ollama

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.ai.di.NetworkModule
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Read-only device-side check for the same Retrofit client Aura uses for Ollama. */
@RunWith(AndroidJUnit4::class)
class OllamaLanConnectivityInstrumentedTest {
    @Test
    fun phoneSocketCanReadOllamaThroughAdbReverseTunnel() {
        val arguments = InstrumentationRegistry.getArguments()
        val baseUrl = requireNotNull(arguments.getString(ARG_BASE_URL)) {
            "Pass the PC Ollama address with instrumentation argument '$ARG_BASE_URL'."
        }
        val endpoint = java.net.URL("$baseUrl/api/version")
        Socket().use { socket ->
            socket.connect(InetSocketAddress(endpoint.host, endpoint.port), 5_000)
            socket.soTimeout = 10_000
            socket.getOutputStream().write(
                "GET ${endpoint.file} HTTP/1.1\r\nHost: ${endpoint.host}\r\nConnection: close\r\n\r\n"
                    .toByteArray(Charsets.US_ASCII),
            )
            socket.getOutputStream().flush()
            val response = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
            val status = response.readLine().orEmpty()
            var contentLength = 0
            while (true) {
                val header = response.readLine() ?: error("Ollama closed before completing its response headers.")
                if (header.isBlank()) break
                if (header.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = header.substringAfter(':').trim().toIntOrNull() ?: 0
                }
            }
            assertTrue("Ollama did not return HTTP 200: $status", status.contains(" 200 "))
            assertTrue("Ollama did not return a response body.", contentLength > 0)
            val body = CharArray(contentLength)
            var offset = 0
            while (offset < body.size) {
                val count = response.read(body, offset, body.size - offset)
                if (count < 0) error("Ollama closed before sending the response body.")
                offset += count
            }
            assertTrue("Tunnel response did not contain Ollama's version: ${String(body)}", String(body).contains("\"version\""))
        }
    }

    @Test
    fun androidClientCanReadPcVersionAndTagsWithoutLoadingAModel() = runBlocking {
        val arguments = InstrumentationRegistry.getArguments()
        val baseUrl = requireNotNull(arguments.getString(ARG_BASE_URL)) {
            "Pass the PC Ollama address with instrumentation argument '$ARG_BASE_URL'."
        }.trimEnd('/')

        val api = NetworkModule.provideOllamaApi(
            okHttpClient = NetworkModule.provideOkHttpClient()
                .newBuilder()
                .callTimeout(15, TimeUnit.SECONDS)
                .build(),
            json = NetworkModule.provideJson(),
        )
        val versionStartedAt = SystemClock.elapsedRealtime()
        val version = api.version("$baseUrl/api/version")
        Log.i(TAG, "Ollama /api/version completed in ${SystemClock.elapsedRealtime() - versionStartedAt} ms")
        assertTrue("Ollama returned an empty version.", version.version.isNotBlank())

        val tagsStartedAt = SystemClock.elapsedRealtime()
        val modelNames = api.tags("$baseUrl/api/tags").models.map { it.name }
        Log.i(TAG, "Ollama /api/tags completed in ${SystemClock.elapsedRealtime() - tagsStartedAt} ms with ${modelNames.size} model(s)")
        assertTrue("Ollama returned a model with a blank name: $modelNames", modelNames.none(String::isBlank))
    }

    @Test
    fun androidClientReadsConfiguredPcVersionAndInstalledModels() = runBlocking {
        val arguments = InstrumentationRegistry.getArguments()
        val baseUrl = requireNotNull(arguments.getString(ARG_BASE_URL)) {
            "Pass the PC Ollama address with instrumentation argument '$ARG_BASE_URL'."
        }.trimEnd('/')
        val expectedModel = requireNotNull(arguments.getString(ARG_EXPECTED_MODEL)) {
            "Pass the saved local model with instrumentation argument '$ARG_EXPECTED_MODEL'."
        }

        val api = NetworkModule.provideOllamaApi(
            okHttpClient = NetworkModule.provideOkHttpClient()
                .newBuilder()
                .callTimeout(15, TimeUnit.SECONDS)
                .build(),
            json = NetworkModule.provideJson(),
        )
        val version = api.version("$baseUrl/api/version")
        assertTrue("Ollama returned an empty version.", version.version.isNotBlank())

        val modelNames = api.tags("$baseUrl/api/tags").models.map { it.name }
        assertTrue(
            "Ollama at $baseUrl did not list the saved model '$expectedModel'. Found: $modelNames",
            expectedModel in modelNames,
        )
    }

    private companion object {
        const val TAG = "AuraOllamaLanCheck"
        const val ARG_BASE_URL = "ollamaBaseUrl"
        const val ARG_EXPECTED_MODEL = "ollamaExpectedModel"
    }
}

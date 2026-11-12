package com.aura.ai.dj.remote

import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.util.ArrayDeque

class VirtualDjClientTest {
    @Test
    fun connectionCheckUsesTheDocumentedQueryEndpointAndBearerHeader() = runBlocking {
        val requests = mutableListOf<Request>()
        val (settings, client) = setup(
            responses = listOf(ResponseSpec(200, "12:34")),
            requests = requests,
            password = "unit-test-password",
        )

        val result = VirtualDjClient(settings, client).testConnection()

        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().contains("Connected to VirtualDJ at 192.168.1.20:8899"))
        assertEquals(1, requests.size)
        assertEquals("POST", requests.single().method)
        assertEquals("/query", requests.single().url.encodedPath)
        assertEquals("get_clock", requests.single().bodyText())
        assertEquals("Bearer unit-test-password", requests.single().header("Authorization"))
    }

    @Test
    fun startAutomixChecksStateBeforeAndAfterSendingTheToggle() = runBlocking {
        val requests = mutableListOf<Request>()
        val (settings, client) = setup(
            responses = listOf(
                ResponseSpec(200, "false"),
                ResponseSpec(200, "true"),
                ResponseSpec(200, "true"),
            ),
            requests = requests,
        )

        val result = VirtualDjClient(settings, client).perform(VirtualDjAction.START_AUTOMIX)

        assertTrue(result.isSuccess)
        assertEquals("Started VirtualDJ Automix using the PC's Automix list.", result.getOrThrow())
        assertEquals(listOf("/query", "/execute", "/query"), requests.map { it.url.encodedPath })
        assertEquals(listOf("automix", "automix", "automix"), requests.map { it.bodyText() })
    }

    @Test
    fun queueActionUsesTheDocumentedExecuteEndpointAndSelectedTrackScript() = runBlocking {
        val requests = mutableListOf<Request>()
        val (settings, client) = setup(
            responses = listOf(ResponseSpec(200, "true")),
            requests = requests,
        )

        val result = VirtualDjClient(settings, client).perform(VirtualDjAction.QUEUE_SELECTED_TRACKS)

        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().contains("Sent the selected VirtualDJ browser tracks"))
        assertEquals("/execute", requests.single().url.encodedPath)
        assertEquals("automix_add_next", requests.single().bodyText())
    }

    @Test
    fun reportsNetworkControlAuthenticationFailuresClearly() = runBlocking {
        val requests = mutableListOf<Request>()
        val (settings, client) = setup(
            responses = listOf(ResponseSpec(401, "Unauthorized")),
            requests = requests,
            password = "wrong-password",
        )

        val result = VirtualDjClient(settings, client).testConnection()

        assertFalse(result.isSuccess)
        assertEquals(
            "VirtualDJ Network Control rejected the password or is not authorized for this license.",
            result.exceptionOrNull()?.message,
        )
        assertEquals("Bearer wrong-password", requests.single().header("Authorization"))
    }

    @Test
    fun refusesPublicHostsBeforeSendingAnyRequest() = runBlocking {
        val requests = mutableListOf<Request>()
        val (settings, client) = setup(
            responses = emptyList(),
            requests = requests,
            host = "8.8.8.8",
        )

        val result = VirtualDjClient(settings, client).testConnection()

        assertFalse(result.isSuccess)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("private Wi-Fi IPv4"))
        assertTrue(requests.isEmpty())
    }

    private fun setup(
        responses: List<ResponseSpec>,
        requests: MutableList<Request>,
        password: String? = null,
        host: String = "192.168.1.20",
    ): Pair<SettingsRepository, OkHttpClient> {
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(
            flowOf(T1000Settings(virtualDjHost = host, virtualDjPort = 8899)),
        )
        whenever(settings.virtualDjPassword()).thenReturn(password)
        val queuedResponses = ArrayDeque(responses)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                requests += request
                val spec = queuedResponses.removeFirst()
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(spec.code)
                    .message(if (spec.code in 200..299) "OK" else "Unauthorized")
                    .body(spec.body.toResponseBody("text/plain; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        return settings to client
    }

    private fun Request.bodyText(): String = Buffer().also { body?.writeTo(it) }.readUtf8()

    private data class ResponseSpec(val code: Int, val body: String)
}

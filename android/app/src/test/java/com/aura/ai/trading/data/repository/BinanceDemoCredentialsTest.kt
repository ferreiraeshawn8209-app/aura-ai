package com.aura.ai.trading.data.repository

import com.aura.ai.core.security.SecureStorage
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import java.util.concurrent.atomic.AtomicReference

class BinanceDemoCredentialsTest {
    @Test
    fun validatesAgainstDemoAccountAndDoesNotPutSecretInRequest() = kotlinx.coroutines.runBlocking {
        val captured = AtomicReference<Request>()
        val repository = repository(captured, 200, """{"balances":[{"asset":"USDT","free":"50","locked":"0"}]}""")

        val result = repository.validateDemoCredentials("demo-api-key", "demo-api-secret")

        assertTrue(result.isSuccess)
        assertEquals("USDT", result.getOrThrow().single().asset)
        assertEquals("demo-api-key", captured.get().header("X-MBX-APIKEY"))
        assertEquals("demo-api.binance.com", captured.get().url.host)
        assertEquals("/api/v3/account", captured.get().url.encodedPath)
        assertTrue(captured.get().url.queryParameter("signature").orEmpty().matches(Regex("[0-9a-f]{64}")))
        assertFalse(captured.get().url.toString().contains("demo-api-secret"))
    }

    @Test
    fun rejectsInvalidCredentialsWithoutReturningOrPersistingThem() = kotlinx.coroutines.runBlocking {
        val captured = AtomicReference<Request>()
        val repository = repository(captured, 401, """{"code":-2015,"msg":"Invalid API-key, IP, or permissions."}""")

        val result = repository.validateDemoCredentials("bad-key", "bad-secret")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("401"))
        assertFalse(result.exceptionOrNull()?.message.orEmpty().contains("bad-secret"))
        assertEquals("bad-key", captured.get().header("X-MBX-APIKEY"))
    }

    @Test
    fun blankCredentialsAreRejectedBeforeAnyNetworkRequest() = kotlinx.coroutines.runBlocking {
        val captured = AtomicReference<Request>()
        val repository = repository(captured, 200, """{"balances":[]}""")

        val result = repository.validateDemoCredentials(" ", "secret")

        assertTrue(result.isFailure)
        assertEquals(null, captured.get())
    }

    private fun repository(captured: AtomicReference<Request>, status: Int, payload: String) =
        BinanceDemoTradingRepository(
            client = OkHttpClient.Builder().addInterceptor { chain ->
                captured.set(chain.request())
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(status)
                    .message(if (status in 200..299) "OK" else "Unauthorized")
                    .body(payload.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }.build(),
            secureStorage = mock<SecureStorage>(),
            json = Json { ignoreUnknownKeys = true },
        )
}

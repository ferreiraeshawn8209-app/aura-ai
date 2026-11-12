package com.aura.ai.trading.data.repository

import com.aura.ai.core.security.SecureStorage
import kotlinx.coroutines.runBlocking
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
import org.mockito.kotlin.whenever
import java.util.concurrent.atomic.AtomicReference

class BinanceDemoOrderCancellationTest {
    @Test
    fun sendsSignedDemoCancellationAndRequiresTheMatchingCanceledOrder() = runBlocking {
        val captured = AtomicReference<Request?>()
        val storage = storageWithDemoCredentials()
        val repository = repository(captured, storage) { request ->
            response(request, 200, """{"symbol":"BTCUSDT","orderId":42,"status":"CANCELED"}""")
        }

        val result = repository.cancelOrder(" btcusdt ", "42")

        assertTrue("Cancellation failed: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(true, result.getOrThrow())
        val request = captured.get()!!
        assertEquals("DELETE", request.method)
        assertEquals("demo-api.binance.com", request.url.host)
        assertEquals("/api/v3/order", request.url.encodedPath)
        assertEquals("BTCUSDT", request.url.queryParameter("symbol"))
        assertEquals("42", request.url.queryParameter("orderId"))
        assertTrue(request.url.queryParameter("signature").orEmpty().matches(Regex("[0-9a-f]{64}")))
        assertEquals("demo-api-key", request.header("X-MBX-APIKEY"))
        assertFalse(request.url.toString().contains("demo-api-secret"))
    }

    @Test
    fun rejectsInvalidOrderIdsBeforeMakingARequest() = runBlocking {
        val captured = AtomicReference<Request?>()
        val repository = repository(captured, storageWithDemoCredentials()) { request ->
            response(request, 200, """{"symbol":"BTCUSDT","orderId":42,"status":"CANCELED"}""")
        }

        val result = repository.cancelOrder("BTCUSDT", "0")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("valid order ID"))
        assertEquals(null, captured.get())
    }

    @Test
    fun doesNotReportSuccessWhenTheExchangeReturnsAnotherStatusOrOrder() = runBlocking {
        val filledOrderRepository = repository(AtomicReference(), storageWithDemoCredentials()) { request ->
            response(request, 200, """{"symbol":"BTCUSDT","orderId":42,"status":"FILLED"}""")
        }
        val differentOrderRepository = repository(AtomicReference(), storageWithDemoCredentials()) { request ->
            response(request, 200, """{"symbol":"BTCUSDT","orderId":99,"status":"CANCELED"}""")
        }
        val differentSymbolRepository = repository(AtomicReference(), storageWithDemoCredentials()) { request ->
            response(request, 200, """{"symbol":"ETHUSDT","orderId":42,"status":"CANCELED"}""")
        }

        val filled = filledOrderRepository.cancelOrder("BTCUSDT", "42")
        val different = differentOrderRepository.cancelOrder("BTCUSDT", "42")
        val differentSymbol = differentSymbolRepository.cancelOrder("BTCUSDT", "42")

        assertTrue("A FILLED response must not be accepted: ${filled.exceptionOrNull()}", filled.isFailure)
        assertTrue(filled.exceptionOrNull()?.message.orEmpty().contains("FILLED"))
        assertTrue(different.isFailure)
        assertTrue(different.exceptionOrNull()?.message.orEmpty().contains("different order ID"))
        assertTrue(differentSymbol.isFailure)
        assertTrue(differentSymbol.exceptionOrNull()?.message.orEmpty().contains("different symbol"))
    }

    @Test
    fun onlyOpenOrPartiallyFilledOrdersAreOfferedForCancellation() {
        assertTrue(BinanceDemoOrderPolicy.isCancellable("NEW"))
        assertTrue(BinanceDemoOrderPolicy.isCancellable("partially_filled"))
        assertFalse(BinanceDemoOrderPolicy.isCancellable("FILLED"))
        assertFalse(BinanceDemoOrderPolicy.isCancellable("CANCELED"))
        assertFalse(BinanceDemoOrderPolicy.isCancellable("EXPIRED"))
    }

    private fun storageWithDemoCredentials(): SecureStorage = mock<SecureStorage>().also { storage ->
        whenever(storage.getSecret("binance_demo_api_key")).thenReturn("demo-api-key")
        whenever(storage.getSecret("binance_demo_api_secret")).thenReturn("demo-api-secret")
    }

    private fun repository(
        captured: AtomicReference<Request?>,
        storage: SecureStorage,
        responseFactory: (Request) -> Response,
    ) = BinanceDemoTradingRepository(
        client = OkHttpClient.Builder().addInterceptor { chain ->
            captured.set(chain.request())
            responseFactory(chain.request())
        }.build(),
        secureStorage = storage,
        json = Json { ignoreUnknownKeys = true },
    )

    private fun response(request: Request, status: Int, body: String) =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(status)
            .message(if (status in 200..299) "OK" else "Bad Request")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()
}

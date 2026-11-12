package com.aura.ai.trading.data.repository

import com.aura.ai.core.security.SecureStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Timeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class BinanceDemoRequestPolicyTest {
    @Test
    fun exchangeRestRequestsHaveAFifteenSecondTotalTimeout() = runBlocking {
        val repository = BinanceDemoTradingRepository(OkHttpClient(), mock<SecureStorage>(), Json)
        val suppliedRequest = Request.Builder().url("https://data-api.binance.vision/api/v3/ticker/24hr?symbol=BTCUSDT").build()

        val call = repository.newDemoCall(suppliedRequest)

        assertEquals(15_000L, TimeUnit.NANOSECONDS.toMillis(call.timeout().timeoutNanos()))
    }

    @Test
    fun cancellingAnExchangeRequestCancelsItsUnderlyingOkHttpCall() = runBlocking {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val cancelled = CountDownLatch(1)
        val call = mock<Call>()
        whenever(call.timeout()).thenReturn(Timeout())
        whenever(call.execute()).thenAnswer {
            started.countDown()
            release.await(5, TimeUnit.SECONDS)
            throw IOException("Request cancelled by test")
        }
        doAnswer { cancelled.countDown(); null }.whenever(call).cancel()
        val client = mock<OkHttpClient>()
        whenever(client.newCall(any())).thenReturn(call)
        val repository = BinanceDemoTradingRepository(client, mock<SecureStorage>(), Json)

        val request = launch(Dispatchers.IO) { repository.getMarketData("BTCUSDT") }
        try {
            assertTrue(withContext(Dispatchers.IO) { started.await(5, TimeUnit.SECONDS) })
            request.cancel()
            assertTrue(withContext(Dispatchers.IO) { cancelled.await(5, TimeUnit.SECONDS) })
        } finally {
            release.countDown()
        }
        request.join()

        assertTrue(request.isCancelled)
    }
}

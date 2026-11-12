package com.aura.ai.trading.data.repository

import com.aura.ai.core.security.SecureStorage
import com.aura.ai.trading.domain.AssetBalance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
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
import java.util.concurrent.CopyOnWriteArrayList

class BinanceDemoPositionRepositoryTest {
    @Test
    fun loadsOpenUsdtSpotPositionsFromDemoBalancesAndTradeFills() = runBlocking {
        val requests = CopyOnWriteArrayList<Request>()
        val repository = repository(requests)

        val positions = repository.getPositions().getOrThrow()

        assertEquals(1, positions.size)
        val position = positions.single()
        assertEquals("BTCUSDT", position.symbol)
        assertEquals(0.4995, position.quantity, 1e-10)
        assertEquals(10_000.0 / 0.4995, position.entryPrice, 1e-8)
        assertEquals(21_000.0, position.currentPrice, 1e-10)
        assertTrue(position.pnl > 0.0)

        val accountRequest = requests.single { it.url.encodedPath == "/api/v3/account" }
        assertEquals("demo-api.binance.com", accountRequest.url.host)
        assertTrue(accountRequest.url.queryParameter("signature").orEmpty().matches(Regex("[0-9a-f]{64}")))
        assertEquals("demo-api-key", accountRequest.header("X-MBX-APIKEY"))

        val symbolsRequest = requests.single { it.url.encodedPath == "/api/v3/exchangeInfo" }
        assertEquals("demo-api.binance.com", symbolsRequest.url.host)
        val tradesRequest = requests.single { it.url.encodedPath == "/api/v3/myTrades" }
        assertEquals("BTCUSDT", tradesRequest.url.queryParameter("symbol"))
        assertTrue(tradesRequest.url.queryParameter("signature").orEmpty().matches(Regex("[0-9a-f]{64}")))
        assertEquals("data-api.binance.vision", requests.single { it.url.encodedPath == "/api/v3/ticker/24hr" }.url.host)
        assertFalse(requests.any { it.url.host == "api.binance.com" })
    }

    @Test
    fun watchPositionsEmitsAnExchangeBackedSnapshotAndStopsWhenCollectedOnce() = runBlocking {
        val requests = CopyOnWriteArrayList<Request>()
        val snapshot = repository(requests).watchPositions().first()

        assertEquals(listOf("BTCUSDT"), snapshot.map { it.symbol })
        assertEquals(1, requests.count { it.url.encodedPath == "/api/v3/account" })
    }

    @Test
    fun positionDiscoveryOnlySelectsHeldAssetsWithTradableSpotUsdtPairs() {
        val balances = listOf(
            AssetBalance("BTC", 0.1, 0.0),
            AssetBalance("ETH", 0.0, 0.0),
            AssetBalance("USDT", 100.0, 0.0),
            AssetBalance("XRP", 0.5, 0.0),
        )
        val symbols = listOf(
            symbol("BTCUSDT", "BTC", "USDT"),
            symbol("BTCUSDC", "BTC", "USDC"),
            symbol("ETHUSDT", "ETH", "USDT"),
            symbol("XRPUSDT", "XRP", "USDT", spot = false),
            symbol("LTCUSDT", "LTC", "USDT", status = "HALT"),
        )

        assertEquals(
            listOf("BTCUSDT"),
            BinanceDemoPositionPolicy.selectUsdtPositions(balances, symbols).map { it.symbol },
        )
    }

    private fun repository(requests: MutableList<Request>): BinanceDemoTradingRepository {
        val storage = mock<SecureStorage>().also {
            whenever(it.getSecret("binance_demo_api_key")).thenReturn("demo-api-key")
            whenever(it.getSecret("binance_demo_api_secret")).thenReturn("demo-api-secret")
        }
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            val body = when (request.url.encodedPath) {
                "/api/v3/account" -> """{"balances":[{"asset":"BTC","free":"0.5","locked":"0"},{"asset":"ETH","free":"0","locked":"0"},{"asset":"USDT","free":"1000","locked":"0"}]}"""
                "/api/v3/exchangeInfo" -> """{"symbols":[{"symbol":"BTCUSDT","baseAsset":"BTC","quoteAsset":"USDT","status":"TRADING","isSpotTradingAllowed":true},{"symbol":"ETHUSDT","baseAsset":"ETH","quoteAsset":"USDT","status":"TRADING","isSpotTradingAllowed":true},{"symbol":"BTCUSDC","baseAsset":"BTC","quoteAsset":"USDC","status":"TRADING","isSpotTradingAllowed":true}]}"""
                "/api/v3/myTrades" -> """[{"id":1,"qty":"0.5","quoteQty":"10000","commission":"0.0005","commissionAsset":"BTC","isBuyer":true,"time":100}]"""
                "/api/v3/ticker/24hr" -> """{"symbol":"BTCUSDT","lastPrice":"21000","priceChange":"100","priceChangePercent":"0.48","highPrice":"22000","lowPrice":"20000","volume":"123"}"""
                else -> error("Unexpected demo request: ${request.url}")
            }
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody())
                .build()
        }.build()
        return BinanceDemoTradingRepository(client, storage, Json { ignoreUnknownKeys = true })
    }

    private fun symbol(
        symbol: String,
        base: String,
        quote: String,
        status: String = "TRADING",
        spot: Boolean = true,
    ) = BinanceDemoSpotSymbol(symbol, base, quote, status, spot)
}

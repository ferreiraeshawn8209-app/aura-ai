package com.aura.ai.trading.data.repository

import com.aura.ai.core.security.SecureStorage
import com.aura.ai.trading.domain.AssetBalance
import com.aura.ai.trading.domain.MarketData
import com.aura.ai.trading.domain.Order
import com.aura.ai.trading.domain.Position
import com.aura.ai.trading.domain.DemoOrderReceipt
import com.aura.ai.trading.domain.repository.ITradingRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/** Binance Spot Demo Mode only. The production exchange URL is deliberately not used here. */
@Singleton
class BinanceDemoTradingRepository @Inject constructor(
    private val client: OkHttpClient,
    private val secureStorage: SecureStorage,
    private val json: Json,
) : ITradingRepository {

    fun saveDemoCredentials(apiKey: String, apiSecret: String) {
        secureStorage.saveSecret(DEMO_API_KEY, apiKey.trim())
        secureStorage.saveSecret(DEMO_API_SECRET, apiSecret.trim())
    }

    fun hasDemoCredentials(): Boolean =
        secureStorage.hasSecret(DEMO_API_KEY) && secureStorage.hasSecret(DEMO_API_SECRET)

    suspend fun validateDemoCredentials(apiKey: String, apiSecret: String): Result<List<AssetBalance>> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(apiKey.isNotBlank()) { "Enter the Binance Demo API key." }
                require(apiSecret.isNotBlank()) { "Enter the Binance Demo API secret." }
                fetchBalances(apiKey.trim(), apiSecret.trim())
            }
        }

    override suspend fun getMarketData(symbol: String): Result<MarketData> = withContext(Dispatchers.IO) { runCatching {
        val normalized = normalizeSymbol(symbol)
        val url = "$PUBLIC_BASE/api/v3/ticker/24hr".toHttpUrl().newBuilder()
            .addQueryParameter("symbol", normalized)
            .build()
        val request = Request.Builder().url(url).get().build()
        newDemoCall(request).executeCancellable().use { response ->
            val body = response.body?.string().orEmpty()
            check(response.isSuccessful) { apiError(body, "Market price request failed (${response.code})") }
            BinanceDemoMarketDataParser.parse(json, body)
        }
    } }

    override suspend fun getBalances(): Result<List<AssetBalance>> = withContext(Dispatchers.IO) { runCatching {
        val (apiKey, secret) = demoCredentials()
        fetchBalances(apiKey, secret)
    } }

    private fun demoCredentials(): Pair<String, String> {
        val apiKey = secureStorage.getSecret(DEMO_API_KEY)?.takeIf(String::isNotBlank)
            ?: error("Add your Binance Demo API key in Trading settings first.")
        val secret = secureStorage.getSecret(DEMO_API_SECRET)?.takeIf(String::isNotBlank)
            ?: error("Add your Binance Demo API secret in Trading settings first.")
        return apiKey to secret
    }

    private suspend fun fetchBalances(apiKey: String, secret: String): List<AssetBalance> {
        val params = listOf(
            "omitZeroBalances" to "true",
            "timestamp" to System.currentTimeMillis().toString(),
            "recvWindow" to "5000",
        )
        val query = params.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
        val signature = BinanceRequestSigner.hmacSha256(secret, query)
        val request = Request.Builder()
            .url("$DEMO_BASE/api/v3/account?$query&signature=$signature")
            .header("X-MBX-APIKEY", apiKey)
            .get()
            .build()

        newDemoCall(request).executeCancellable().use { response ->
            val body = response.body?.string().orEmpty()
            check(response.isSuccessful) { apiError(body, "Binance demo account request failed (${response.code})") }
            return BinanceDemoAccountParser.parse(json, body)
        }
    }

    override suspend fun getPositions(): Result<List<Position>> = withContext(Dispatchers.IO) { runCatching {
        val (apiKey, secret) = demoCredentials()
        val balances = fetchBalances(apiKey, secret)
        val symbols = fetchSpotSymbols()
        BinanceDemoPositionPolicy.selectUsdtPositions(balances, symbols)
            .mapNotNull { symbol -> fetchPosition(symbol, apiKey, secret) }
    } }

    override suspend fun getPosition(symbol: String): Result<Position?> = withContext(Dispatchers.IO) { runCatching {
        val (apiKey, secret) = demoCredentials()
        val normalized = normalizeSymbol(symbol)
        val symbolInfo = fetchSpotSymbols(normalized).singleOrNull { it.symbol.equals(normalized, true) }
            ?: error("Binance does not recognize the Spot symbol $normalized.")
        require(symbolInfo.status == "TRADING" && symbolInfo.isSpotTradingAllowed) {
            "$normalized is not currently enabled for Spot trading."
        }
        fetchPosition(symbolInfo, apiKey, secret)
    } }

    private suspend fun fetchPosition(
        symbol: BinanceDemoSpotSymbol,
        apiKey: String,
        secret: String,
    ): Position? {
        val params = listOf(
            "symbol" to symbol.symbol,
            "limit" to MAX_POSITION_FILLS.toString(),
            "timestamp" to System.currentTimeMillis().toString(),
            "recvWindow" to "5000",
        )
        val query = params.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
        val signature = BinanceRequestSigner.hmacSha256(secret, query)
        val request = Request.Builder()
            .url("$DEMO_BASE/api/v3/myTrades?$query&signature=$signature")
            .header("X-MBX-APIKEY", apiKey)
            .get()
            .build()
        val fills = newDemoCall(request).executeCancellable().use { response ->
            val body = response.body?.string().orEmpty()
            check(response.isSuccessful) { apiError(body, "Binance demo trade history failed (${response.code})") }
            BinanceDemoPositionParser.parseFills(json, body)
        }
        val currentPrice = getMarketData(symbol.symbol).getOrThrow().price
        return SpotPositionCalculator.calculate(
            symbol.symbol,
            symbol.baseAsset,
            symbol.quoteAsset,
            fills,
            currentPrice,
        )
    }

    private suspend fun fetchSpotSymbols(symbol: String? = null): List<BinanceDemoSpotSymbol> {
        val urlBuilder = "$DEMO_BASE/api/v3/exchangeInfo".toHttpUrl().newBuilder()
        symbol?.let { urlBuilder.addQueryParameter("symbol", it) }
        val request = Request.Builder().url(urlBuilder.build()).get().build()
        newDemoCall(request).executeCancellable().use { response ->
            val body = response.body?.string().orEmpty()
            check(response.isSuccessful) { apiError(body, "Binance demo symbol lookup failed (${response.code})") }
            return BinanceDemoPositionParser.parseSymbols(json, body)
        }
    }

    override suspend fun placeOrder(order: Order): Result<DemoOrderReceipt> = withContext(Dispatchers.IO) { runCatching {
        val apiKey = secureStorage.getSecret(DEMO_API_KEY)?.takeIf(String::isNotBlank)
            ?: error("Add your Binance Demo API key in Trading settings first.")
        val secret = secureStorage.getSecret(DEMO_API_SECRET)?.takeIf(String::isNotBlank)
            ?: error("Add your Binance Demo API secret in Trading settings first.")
        val symbol = normalizeSymbol(order.symbol)
        val side = order.side.uppercase()
        require(side == "BUY" || side == "SELL") { "Side must be BUY or SELL." }
        require(order.quantity.isFinite() && order.quantity > 0.0) { "Quantity must be greater than zero." }
        require(order.type.uppercase() == "MARKET") { "Only market orders are supported in demo mode right now." }

        val params = listOf(
            "symbol" to symbol,
            "side" to side,
            "type" to "MARKET",
            "quantity" to order.quantity.toString(),
            "timestamp" to System.currentTimeMillis().toString(),
            "recvWindow" to "5000",
        )
        val query = params.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
        val signature = BinanceRequestSigner.hmacSha256(secret, query)
        val request = Request.Builder()
            .url("$DEMO_BASE/api/v3/order")
            .header("X-MBX-APIKEY", apiKey)
            .post("$query&signature=$signature".toRequestBody(FORM_MEDIA_TYPE))
            .build()

        val response = try {
            newDemoCall(request).executeCancellable()
        } catch (error: IOException) {
            throw IOException(BinanceOrderFailurePolicy.connectionMessage, error)
        }
        response.use {
            val body = it.body?.string().orEmpty()
            check(it.isSuccessful) {
                BinanceOrderFailurePolicy.httpMessage(
                    it.code,
                    apiError(body, "Binance demo order failed (${it.code})"),
                )
            }
            BinanceDemoOrderParser.parse(json, body)
        }
    } }

    override suspend fun cancelOrder(symbol: String, orderId: String): Result<Boolean> = withContext(Dispatchers.IO) { runCatching {
        val apiKey = secureStorage.getSecret(DEMO_API_KEY)?.takeIf(String::isNotBlank)
            ?: error("Add your Binance Demo API key in Trading settings first.")
        val secret = secureStorage.getSecret(DEMO_API_SECRET)?.takeIf(String::isNotBlank)
            ?: error("Add your Binance Demo API secret in Trading settings first.")
        val normalizedSymbol = normalizeSymbol(symbol)
        val numericOrderId = orderId.trim().toLongOrNull()?.takeIf { it > 0L }
            ?: error("Choose an open demo order with a valid order ID.")
        val params = listOf(
            "symbol" to normalizedSymbol,
            "orderId" to numericOrderId.toString(),
            "timestamp" to System.currentTimeMillis().toString(),
            "recvWindow" to "5000",
        )
        val query = params.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
        val signature = BinanceRequestSigner.hmacSha256(secret, query)
        val request = Request.Builder()
            .url("$DEMO_BASE/api/v3/order?$query&signature=$signature")
            .header("X-MBX-APIKEY", apiKey)
            .delete()
            .build()
        val response = try {
            newDemoCall(request).executeCancellable()
        } catch (error: IOException) {
            throw IOException(
                "The connection ended before Binance confirmed cancellation. Refresh this symbol's order history before retrying.",
                error,
            )
        }
        response.use {
            val body = it.body?.string().orEmpty()
            if (!it.isSuccessful) {
                val detail = apiError(body, "Binance demo order cancellation failed (${it.code})")
                throw IOException(
                    if (it.code >= 500) "$detail Cancellation status may be unknown; refresh order history before retrying."
                    else detail,
                )
            }
            val canceled = json.parseToJsonElement(body).jsonObject
            val responseSymbol = canceled["symbol"]?.jsonPrimitive?.contentOrNull.orEmpty()
            require(responseSymbol.equals(normalizedSymbol, ignoreCase = true)) {
                "Binance returned a different symbol. Refresh order history before retrying."
            }
            val responseOrderId = canceled["orderId"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
            require(responseOrderId == numericOrderId) {
                "Binance returned a different order ID. Refresh order history before retrying."
            }
            val status = canceled["status"]?.jsonPrimitive?.contentOrNull?.uppercase().orEmpty()
            require(status == "CANCELED") {
                "Binance returned status $status instead of confirming cancellation. Refresh order history."
            }
            true
        }
    } }

    override suspend fun getOrderHistory(symbol: String, limit: Int): Result<List<Order>> = withContext(Dispatchers.IO) { runCatching {
        val apiKey = secureStorage.getSecret(DEMO_API_KEY)?.takeIf(String::isNotBlank)
            ?: error("Add your Binance Demo API key in Trading settings first.")
        val secret = secureStorage.getSecret(DEMO_API_SECRET)?.takeIf(String::isNotBlank)
            ?: error("Add your Binance Demo API secret in Trading settings first.")
        val normalized = normalizeSymbol(symbol)
        val params = listOf(
            "symbol" to normalized,
            "limit" to limit.coerceIn(1, 100).toString(),
            "timestamp" to System.currentTimeMillis().toString(),
            "recvWindow" to "5000",
        )
        val query = params.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
        val signature = BinanceRequestSigner.hmacSha256(secret, query)
        val request = Request.Builder()
            .url("$DEMO_BASE/api/v3/allOrders?$query&signature=$signature")
            .header("X-MBX-APIKEY", apiKey)
            .get()
            .build()

        newDemoCall(request).executeCancellable().use { response ->
            val body = response.body?.string().orEmpty()
            check(response.isSuccessful) { apiError(body, "Binance demo order history failed (${response.code})") }
            val json = org.json.JSONArray(body)
            List(json.length()) { index ->
                val item = json.getJSONObject(index)
                val price = item.optString("price").toDoubleOrNull()?.takeIf { it > 0.0 }
                Order(
                    id = item.getLong("orderId").toString(),
                    symbol = item.optString("symbol", normalized),
                    type = item.optString("type", "MARKET"),
                    side = item.optString("side", ""),
                    quantity = item.optString("origQty").toDoubleOrNull() ?: 0.0,
                    price = price,
                    status = item.optString("status", "UNKNOWN"),
                    timestamp = item.optLong("time", item.optLong("updateTime", 0L)),
                )
            }.sortedByDescending(Order::timestamp)
        }
    } }

    override fun watchMarketData(symbol: String): Flow<MarketData> = callbackFlow {
        val normalized = runCatching { normalizeSymbol(symbol) }.getOrElse {
            close(it)
            return@callbackFlow
        }
        val request = Request.Builder()
            .url("$DEMO_STREAM_BASE/ws/${normalized.lowercase()}@ticker")
            .build()
        val socket = client.newWebSocket(request, object : okhttp3.WebSocketListener() {
            override fun onMessage(webSocket: okhttp3.WebSocket, text: String) {
                runCatching {
                    val json = JSONObject(text)
                    MarketData(
                        symbol = json.getString("s"),
                        price = json.getString("c").toDouble(),
                        change = json.getString("p").toDouble(),
                        changePercent = json.getString("P").toDouble(),
                        high = json.getString("h").toDouble(),
                        low = json.getString("l").toDouble(),
                        volume = json.getString("v").toDouble().toLong(),
                        timestamp = json.optLong("E", System.currentTimeMillis()),
                    )
                }.onSuccess { trySend(it) }
                    .onFailure { close(it) }
            }

            override fun onFailure(webSocket: okhttp3.WebSocket, t: Throwable, response: okhttp3.Response?) {
                val code = response?.code
                close(
                    BinanceMarketStreamException(
                        message = if (code == null) {
                            "Binance demo market stream disconnected."
                        } else {
                            "Binance demo market stream rejected the request (HTTP $code)."
                        },
                        cause = t,
                        retryable = code == null || code >= 500 || code == 429,
                    ),
                )
            }

            override fun onClosed(webSocket: okhttp3.WebSocket, code: Int, reason: String) {
                close(BinanceMarketStreamException("Market stream disconnected: $reason (code $code).", retryable = true))
            }
        })
        awaitClose { socket.close(1000, "Screen closed") }
    }

    override fun watchPositions(): Flow<List<Position>> = flow {
        while (true) {
            emit(getPositions().getOrThrow())
            delay(POSITION_REFRESH_INTERVAL_MS)
        }
    }

    private fun normalizeSymbol(symbol: String): String {
        val normalized = symbol.trim().uppercase()
        require(normalized.matches(Regex("[A-Z0-9]{5,20}"))) { "Enter a Binance spot symbol such as BTCUSDT." }
        return normalized
    }

    private fun apiError(body: String, fallback: String): String = runCatching {
        JSONObject(body).optString("msg").takeIf(String::isNotBlank) ?: fallback
    }.getOrDefault(fallback)

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
        .replace("+", "%20")

    internal fun newDemoCall(request: Request): Call = client.newCall(request).apply {
        timeout().timeout(REST_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    private companion object {
        const val DEMO_BASE = "https://demo-api.binance.com"
        const val PUBLIC_BASE = "https://data-api.binance.vision"
        const val DEMO_STREAM_BASE = "wss://demo-stream.binance.com"
        const val DEMO_API_KEY = "binance_demo_api_key"
        const val DEMO_API_SECRET = "binance_demo_api_secret"
        const val REST_CALL_TIMEOUT_SECONDS = 15L
        val FORM_MEDIA_TYPE = "application/x-www-form-urlencoded".toMediaType()
    }
}

/** Abort an in-flight exchange request immediately when its screen or task is cancelled. */
@OptIn(InternalCoroutinesApi::class)
private suspend fun Call.executeCancellable(): Response {
    val cancellationRegistration = currentCoroutineContext().job.invokeOnCompletion(
        onCancelling = true,
        invokeImmediately = true,
    ) { cause ->
        if (cause is CancellationException) cancel()
    }
    return try {
        execute()
    } finally {
        cancellationRegistration.dispose()
    }
}

internal class BinanceMarketStreamException(
    message: String,
    cause: Throwable? = null,
    val retryable: Boolean,
) : IOException(message, cause)

internal object BinanceRequestSigner {
    fun hmacSha256(secret: String, payload: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(payload.toByteArray(StandardCharsets.UTF_8)).joinToString("") { byte ->
            byte.toInt().and(0xFF).toString(16).padStart(2, '0')
        }
    }
}

internal object BinanceOrderFailurePolicy {
    const val connectionMessage = "The connection ended before Binance confirmed the demo order. Its status may be unknown; refresh order history before retrying."

    fun httpMessage(statusCode: Int, detail: String): String =
        if (statusCode >= 500) "$detail Order status may be unknown; refresh order history before retrying." else detail
}

internal object BinanceDemoOrderPolicy {
    fun isCancellable(status: String): Boolean = status.uppercase() in CANCELLABLE_STATUSES

    private val CANCELLABLE_STATUSES = setOf("NEW", "PARTIALLY_FILLED")
}

internal object BinanceDemoAccountParser {
    fun parse(json: Json, payload: String): List<AssetBalance> =
        json.decodeFromString<BinanceDemoAccountResponse>(payload).balances
            .map { balance ->
                val free = balance.free.toDoubleOrNull()?.takeIf(Double::isFinite)
                    ?: error("Binance returned an invalid free balance for ${balance.asset}.")
                val locked = balance.locked.toDoubleOrNull()?.takeIf(Double::isFinite)
                    ?: error("Binance returned an invalid locked balance for ${balance.asset}.")
                require(balance.asset.isNotBlank() && free >= 0.0 && locked >= 0.0) {
                    "Binance returned an invalid account balance."
                }
                AssetBalance(balance.asset, free, locked)
            }
            .filter { it.total > 0.0 }
            .sortedBy(AssetBalance::asset)
}

internal object BinanceDemoOrderParser {
    fun parse(json: Json, payload: String): DemoOrderReceipt {
        val response = json.decodeFromString<BinanceDemoOrderResponse>(payload)
        require(response.orderId > 0L) { "Binance did not return a valid demo order ID." }
        require(response.status.isNotBlank()) { "Binance did not return the demo order status." }
        val executedQuantity = response.executedQty.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it >= 0.0 }
            ?: error("Binance returned an invalid executed quantity for the demo order.")
        val cumulativeQuoteQuantity = response.cumulativeQuoteQuantity.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it >= 0.0 }
            ?: error("Binance returned an invalid filled quote quantity for the demo order.")
        return DemoOrderReceipt(
            orderId = response.orderId.toString(),
            status = response.status.uppercase(),
            executedQuantity = executedQuantity,
            cumulativeQuoteQuantity = cumulativeQuoteQuantity,
        )
    }
}

@Serializable
internal data class BinanceDemoOrderResponse(
    val orderId: Long = 0L,
    val status: String = "",
    val executedQty: String = "0",
    @kotlinx.serialization.SerialName("cummulativeQuoteQty")
    val cumulativeQuoteQuantity: String = "0",
)

@Serializable
internal data class BinanceDemoAccountResponse(val balances: List<BinanceDemoAssetBalance> = emptyList())

@Serializable
internal data class BinanceDemoAssetBalance(
    val asset: String = "",
    val free: String = "0",
    val locked: String = "0",
)

private const val MAX_POSITION_FILLS = 1_000
private const val POSITION_REFRESH_INTERVAL_MS = 60_000L

internal data class BinanceDemoSpotSymbol(
    val symbol: String,
    val baseAsset: String,
    val quoteAsset: String,
    val status: String,
    val isSpotTradingAllowed: Boolean,
)

internal object BinanceDemoPositionPolicy {
    /** Spot positions are shown in USDT so the Trading screen can display comparable cost and P/L values. */
    fun selectUsdtPositions(
        balances: List<AssetBalance>,
        symbols: List<BinanceDemoSpotSymbol>,
    ): List<BinanceDemoSpotSymbol> {
        val heldAssets = balances
            .filter { it.total > POSITION_BALANCE_EPSILON }
            .map { it.asset.uppercase() }
            .filterNot { it == USDT }
            .toSet()

        return symbols
            .filter { symbol ->
                symbol.status.equals("TRADING", ignoreCase = true) &&
                    symbol.isSpotTradingAllowed &&
                    symbol.quoteAsset.equals(USDT, ignoreCase = true) &&
                    symbol.baseAsset.uppercase() in heldAssets
            }
            .distinctBy { it.baseAsset.uppercase() }
            .sortedBy { it.symbol }
    }

    private const val USDT = "USDT"
    private const val POSITION_BALANCE_EPSILON = 1e-12
}

internal object BinanceDemoPositionParser {
    fun parseSymbols(json: Json, payload: String): List<BinanceDemoSpotSymbol> {
        val symbols = json.decodeFromString<BinanceDemoExchangeInfoResponse>(payload).symbols
        return symbols.map { item ->
            require(item.symbol.isNotBlank() && item.baseAsset.isNotBlank() && item.quoteAsset.isNotBlank()) {
                "Binance returned incomplete Spot symbol details."
            }
            BinanceDemoSpotSymbol(
                symbol = item.symbol.uppercase(),
                baseAsset = item.baseAsset.uppercase(),
                quoteAsset = item.quoteAsset.uppercase(),
                status = item.status.uppercase(),
                isSpotTradingAllowed = item.isSpotTradingAllowed,
            )
        }
    }

    fun parseFills(json: Json, payload: String): List<SpotTradeFill> {
        val trades = json.decodeFromString<List<BinanceDemoTradeResponse>>(payload)
        require(trades.size < MAX_POSITION_FILLS) {
            "Binance returned the latest $MAX_POSITION_FILLS fills. The full trade history is needed to calculate an accurate position; use Binance Demo to review this symbol's complete history."
        }
        return trades.map { trade ->
            val quantity = trade.qty.toFiniteNonNegative("trade quantity")
            val quoteQuantity = trade.quoteQty.toFiniteNonNegative("filled quote quantity")
            val commission = trade.commission.toFiniteNonNegative("trade commission")
            require(trade.id > 0L && trade.time >= 0L && quantity > 0.0 && trade.commissionAsset.isNotBlank()) {
                "Binance returned an invalid trade fill; position data was not calculated."
            }
            SpotTradeFill(
                id = trade.id,
                quantity = quantity,
                quoteQuantity = quoteQuantity,
                commission = commission,
                commissionAsset = trade.commissionAsset.uppercase(),
                isBuyer = trade.isBuyer,
                timestamp = trade.time,
            )
        }
    }
}

internal object BinanceDemoMarketDataParser {
    fun parse(json: Json, payload: String): MarketData {
        val ticker = json.decodeFromString<BinanceDemoTickerResponse>(payload)
        val price = ticker.lastPrice.toFiniteNonNegative("last price")
        require(ticker.symbol.isNotBlank() && price > 0.0) { "Binance returned invalid market data." }
        return MarketData(
            symbol = ticker.symbol.uppercase(),
            price = price,
            change = ticker.priceChange.toFiniteSigned("price change"),
            changePercent = ticker.priceChangePercent.toFiniteSigned("price change percent"),
            high = ticker.highPrice.toFiniteNonNegative("high price"),
            low = ticker.lowPrice.toFiniteNonNegative("low price"),
            volume = ticker.volume.toFiniteNonNegative("volume").toLong(),
            timestamp = System.currentTimeMillis(),
        )
    }
}

@Serializable
internal data class BinanceDemoExchangeInfoResponse(val symbols: List<BinanceDemoExchangeSymbol> = emptyList())

@Serializable
internal data class BinanceDemoExchangeSymbol(
    val symbol: String = "",
    val baseAsset: String = "",
    val quoteAsset: String = "",
    val status: String = "",
    val isSpotTradingAllowed: Boolean = false,
)

@Serializable
internal data class BinanceDemoTradeResponse(
    val id: Long = 0L,
    val qty: String = "",
    val quoteQty: String = "",
    val commission: String = "",
    val commissionAsset: String = "",
    val isBuyer: Boolean = false,
    val time: Long = 0L,
)

@Serializable
internal data class BinanceDemoTickerResponse(
    val symbol: String = "",
    val lastPrice: String = "",
    val priceChange: String = "",
    val priceChangePercent: String = "",
    val highPrice: String = "",
    val lowPrice: String = "",
    val volume: String = "",
)

private fun String.toFiniteNonNegative(label: String): Double = toDoubleOrNull()
    ?.takeIf { it.isFinite() && it >= 0.0 }
    ?: error("Binance returned an invalid $label.")

private fun String.toFiniteSigned(label: String): Double = toDoubleOrNull()
    ?.takeIf(Double::isFinite)
    ?: error("Binance returned an invalid $label.")

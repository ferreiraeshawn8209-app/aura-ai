package com.aura.ai.ui.trading

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aura.ai.trading.data.repository.BinanceDemoOrderPolicy
import com.aura.ai.trading.data.repository.BinanceDemoTradingRepository
import com.aura.ai.trading.domain.AssetBalance
import com.aura.ai.trading.domain.Order
import com.aura.ai.trading.domain.Position
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TradingUiState(
    val symbol: String = "BTCUSDT",
    val quantity: String = "0.001",
    val side: String = "BUY",
    val price: Double? = null,
    val changePercent: Double? = null,
    val high: Double? = null,
    val low: Double? = null,
    val apiKey: String = "",
    val apiSecret: String = "",
    val savingCredentials: Boolean = false,
    val credentialsSaved: Boolean = false,
    val balances: List<AssetBalance> = emptyList(),
    val balancesLoading: Boolean = false,
    val balancesMessage: String? = null,
    val position: Position? = null,
    val positionLoading: Boolean = false,
    val positionMessage: String? = null,
    val positions: List<Position> = emptyList(),
    val positionsLoading: Boolean = false,
    val positionsMessage: String? = null,
    val orderHistory: List<Order> = emptyList(),
    val historyLoading: Boolean = false,
    val historyMessage: String? = null,
    val cancellingOrderId: String? = null,
    val loading: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class TradingViewModel @Inject constructor(
    private val repository: BinanceDemoTradingRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(TradingUiState(credentialsSaved = repository.hasDemoCredentials()))
    val state = _state.asStateFlow()
    private var marketJob: Job? = null
    private var positionsJob: Job? = null

    init {
        watchMarket()
        if (repository.hasDemoCredentials()) {
            loadOrderHistory()
            loadBalances()
            loadPosition()
            watchPositions()
        }
    }

    fun setSymbol(value: String) {
        _state.update {
            it.copy(
                symbol = value.uppercase(),
                message = null,
                orderHistory = emptyList(),
                historyMessage = null,
                position = null,
                positionMessage = null,
            )
        }
    }
    fun setQuantity(value: String) { _state.update { it.copy(quantity = value, message = null) } }
    fun setSide(value: String) { _state.update { it.copy(side = value, message = null) } }
    fun setApiKey(value: String) { _state.update { it.copy(apiKey = value) } }
    fun setApiSecret(value: String) { _state.update { it.copy(apiSecret = value) } }

    fun loadOrderHistory() {
        val symbol = _state.value.symbol.trim()
        if (!symbol.matches(Regex("[A-Z0-9]{5,20}"))) {
            _state.update { it.copy(historyMessage = "Enter a valid symbol before refreshing order history.") }
            return
        }
        if (!repository.hasDemoCredentials()) {
            _state.update { it.copy(historyMessage = "Connect Binance Demo Mode to view order history.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(historyLoading = true, historyMessage = null) }
            repository.getOrderHistory(symbol, 50).fold(
                onSuccess = { orders ->
                    _state.update {
                        it.copy(
                            historyLoading = false,
                            orderHistory = orders,
                            historyMessage = if (orders.isEmpty()) "No demo orders found for $symbol." else "Showing ${orders.size} recent demo order(s) for $symbol.",
                        )
                    }
                },
                onFailure = { error ->
                    _state.update { it.copy(historyLoading = false, historyMessage = error.message ?: "Could not load demo order history.") }
                },
            )
        }
    }

    fun cancelDemoOrder(order: Order) {
        if (!BinanceDemoOrderPolicy.isCancellable(order.status)) {
            _state.update { it.copy(message = "Only open or partially filled demo orders can be cancelled.") }
            return
        }
        if (_state.value.cancellingOrderId != null) return
        if (!repository.hasDemoCredentials()) {
            _state.update { it.copy(message = "Connect Binance Demo Mode before cancelling an order.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(cancellingOrderId = order.id, message = "Cancelling demo order ${order.id}…") }
            repository.cancelOrder(order.symbol, order.id).fold(
                onSuccess = {
                    _state.update {
                        it.copy(
                            cancellingOrderId = null,
                            message = "Binance confirmed demo order ${order.id} was cancelled.",
                        )
                    }
                    loadOrderHistory()
                    loadBalances()
                    loadPosition()
                    watchPositions()
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            cancellingOrderId = null,
                            message = error.message ?: "Could not confirm cancellation. Refresh demo order history.",
                        )
                    }
                    loadOrderHistory()
                },
            )
        }
    }

    fun loadBalances() {
        if (!repository.hasDemoCredentials()) {
            _state.update { it.copy(balances = emptyList(), balancesMessage = "Connect Binance Demo Mode to view balances.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(balancesLoading = true, balancesMessage = null) }
            repository.getBalances().fold(
                onSuccess = { balances ->
                    _state.update {
                        it.copy(
                            balancesLoading = false,
                            balances = balances,
                            balancesMessage = if (balances.isEmpty()) "No nonzero demo balances were returned." else "Showing simulated Spot account balances.",
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            balancesLoading = false,
                            balancesMessage = error.message ?: "Could not load demo account balances.",
                        )
                    }
                },
            )
        }
    }

    fun loadPosition() {
        val symbol = _state.value.symbol.trim()
        if (!symbol.matches(Regex("[A-Z0-9]{5,20}"))) {
            _state.update { it.copy(position = null, positionMessage = "Enter a valid symbol before refreshing its position.") }
            return
        }
        if (!repository.hasDemoCredentials()) {
            _state.update { it.copy(position = null, positionMessage = "Connect Binance Demo Mode to view positions.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(positionLoading = true, positionMessage = null) }
            repository.getPosition(symbol).fold(
                onSuccess = { position ->
                    _state.update {
                        it.copy(
                            positionLoading = false,
                            position = position,
                            positionMessage = if (position == null) "No open trade-based position for $symbol." else "Average-cost estimate from Binance demo fills.",
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            positionLoading = false,
                            position = null,
                            positionMessage = error.message ?: "Could not calculate the demo position.",
                        )
                    }
                },
            )
        }
    }

    fun watchPositions() {
        if (!repository.hasDemoCredentials()) {
            positionsJob?.cancel()
            positionsJob = null
            _state.update {
                it.copy(
                    positions = emptyList(),
                    positionsLoading = false,
                    positionsMessage = "Connect Binance Demo Mode to view USDT positions.",
                )
            }
            return
        }
        positionsJob?.cancel()
        positionsJob = viewModelScope.launch {
            _state.update { it.copy(positionsLoading = true, positionsMessage = null) }
            repository.watchPositions()
                .catch { error ->
                    _state.update {
                        it.copy(
                            positionsLoading = false,
                            positionsMessage = error.message ?: "Could not load demo positions. Tap Refresh to try again.",
                        )
                    }
                }
                .collect { positions ->
                    _state.update {
                        it.copy(
                            positions = positions,
                            positionsLoading = false,
                            positionsMessage = if (positions.isEmpty()) {
                                "No open positions with a complete trade history and a USDT spot pair."
                            } else {
                                "Average-cost estimates from Binance demo fills · refreshes every minute."
                            },
                        )
                    }
                }
        }
    }

    fun watchMarket() {
        val symbol = _state.value.symbol.trim()
        if (!symbol.matches(Regex("[A-Z0-9]{5,20}"))) {
            _state.update { it.copy(message = "Enter a valid symbol such as BTCUSDT, then tap Refresh price.") }
            return
        }
        marketJob?.cancel()
        marketJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, message = null) }
            repository.watchMarketData(symbol)
                .retryWhen { cause, attempt ->
                    if (!MarketStreamReconnectPolicy.shouldRetry(cause)) return@retryWhen false
                    val retryDelay = MarketStreamReconnectPolicy.delayMillis(attempt)
                    _state.update {
                        it.copy(
                            loading = true,
                            message = "Market stream disconnected. Reconnecting in ${retryDelay / 1_000}s…",
                        )
                    }
                    delay(retryDelay)
                    true
                }
                .catch { error -> _state.update { it.copy(loading = false, message = error.message ?: "Could not load market data.") } }
                .collect { market ->
                    _state.update {
                        it.copy(
                            loading = false,
                            price = market.price,
                            changePercent = market.changePercent,
                            high = market.high,
                            low = market.low,
                            position = it.position?.takeIf { position -> position.symbol == market.symbol }?.let { position ->
                                val pnl = (market.price - position.entryPrice) * position.quantity
                                position.copy(
                                    currentPrice = market.price,
                                    pnl = pnl,
                                    pnlPercent = if (position.entryPrice > 0.0) (market.price - position.entryPrice) / position.entryPrice * 100.0 else 0.0,
                                )
                            },
                            message = "Live Binance demo market stream · ${market.symbol}",
                        )
                    }
                }
        }
    }

    fun saveCredentials() {
        val key = _state.value.apiKey.trim()
        val secret = _state.value.apiSecret.trim()
        if (_state.value.savingCredentials) return
        if (key.isBlank() || secret.isBlank()) {
            _state.update { it.copy(message = "Enter both credentials from Binance Demo Trading.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(savingCredentials = true, message = "Checking credentials with Binance Demo Mode…") }
            repository.validateDemoCredentials(key, secret).fold(
                onSuccess = { balances ->
                    repository.saveDemoCredentials(key, secret)
                    _state.update {
                        it.copy(
                            savingCredentials = false,
                            apiKey = "",
                            apiSecret = "",
                            credentialsSaved = true,
                            balances = balances,
                            balancesMessage = if (balances.isEmpty()) "Connected. No nonzero demo balances were returned." else "Connected to Binance Demo Mode.",
                            message = "Binance Demo credentials verified and saved encrypted on this phone.",
                        )
                    }
                    loadOrderHistory()
                    loadPosition()
                    watchPositions()
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            savingCredentials = false,
                            message = "Credentials were not saved: ${error.message ?: "Binance Demo Mode could not verify them."}",
                        )
                    }
                },
            )
        }
    }

    fun placeDemoOrder() {
        val current = _state.value
        val quantity = current.quantity.toDoubleOrNull()
        if (quantity == null || !quantity.isFinite() || quantity <= 0.0) {
            _state.update { it.copy(message = "Enter a quantity greater than zero.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(loading = true, message = null) }
            val order = Order(
                id = "",
                symbol = current.symbol.trim(),
                type = "MARKET",
                side = current.side,
                quantity = quantity,
                status = "NEW",
                timestamp = System.currentTimeMillis(),
            )
            repository.placeOrder(order).fold(
                onSuccess = { orderRef ->
                    val fillSummary = orderRef.averageFillPrice?.let { averagePrice ->
                        " · filled ${"%.8f".format(orderRef.executedQuantity)} at avg ${"%.8f".format(averagePrice)}"
                    } ?: " · filled ${"%.8f".format(orderRef.executedQuantity)}"
                    val outcome = when (orderRef.status) {
                        "FILLED" -> "filled"
                        "PARTIALLY_FILLED" -> "partially filled"
                        "NEW" -> "accepted; awaiting fill"
                        else -> "not filled (${orderRef.status})"
                    }
                    val message = "Demo ${current.side} $outcome · order ${orderRef.orderId}$fillSummary"
                    _state.update { it.copy(loading = false, message = message) }
                    loadOrderHistory()
                    loadBalances()
                    loadPosition()
                    watchPositions()
                },
                onFailure = { error -> _state.update { it.copy(loading = false, message = error.message ?: "Demo order failed.") } },
            )
        }
    }
}

internal object MarketStreamReconnectPolicy {
    private const val BASE_DELAY_MS = 1_000L
    private const val MAX_DELAY_MS = 30_000L
    private const val MAX_EXPONENT = 5L

    fun shouldRetry(error: Throwable): Boolean =
        (error as? com.aura.ai.trading.data.repository.BinanceMarketStreamException)?.retryable == true

    fun delayMillis(attempt: Long): Long {
        val exponent = attempt.coerceIn(0L, MAX_EXPONENT).toInt()
        return (BASE_DELAY_MS * (1L shl exponent)).coerceAtMost(MAX_DELAY_MS)
    }
}

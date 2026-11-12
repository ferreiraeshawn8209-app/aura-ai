package com.aura.ai.trading.domain.repository

import com.aura.ai.trading.domain.MarketData
import com.aura.ai.trading.domain.AssetBalance
import com.aura.ai.trading.domain.Order
import com.aura.ai.trading.domain.Position
import com.aura.ai.trading.domain.DemoOrderReceipt
import com.aura.ai.trading.domain.TradingSignal
import kotlinx.coroutines.flow.Flow

interface ITradingRepository {
    suspend fun getMarketData(symbol: String): Result<MarketData>
    suspend fun getBalances(): Result<List<AssetBalance>>
    suspend fun getPositions(): Result<List<Position>>
    suspend fun getPosition(symbol: String): Result<Position?>
    suspend fun placeOrder(order: Order): Result<DemoOrderReceipt>
    suspend fun cancelOrder(symbol: String, orderId: String): Result<Boolean>
    suspend fun getOrderHistory(symbol: String, limit: Int = 50): Result<List<Order>>
    fun watchMarketData(symbol: String): Flow<MarketData>
    fun watchPositions(): Flow<List<Position>>
}

package com.aura.ai.trading.data.repository

import com.aura.ai.trading.domain.Position

internal data class SpotTradeFill(
    val id: Long,
    val quantity: Double,
    val quoteQuantity: Double,
    val commission: Double,
    val commissionAsset: String,
    val isBuyer: Boolean,
    val timestamp: Long,
)

/** Calculates an average-cost spot position from the fills returned for one symbol. */
internal object SpotPositionCalculator {
    fun calculate(
        symbol: String,
        baseAsset: String,
        quoteAsset: String,
        fills: List<SpotTradeFill>,
        currentPrice: Double,
    ): Position? {
        require(currentPrice.isFinite() && currentPrice >= 0.0) { "The current market price is invalid." }
        var openQuantity = 0.0
        var costBasis = 0.0

        fills.sortedWith(compareBy<SpotTradeFill> { it.timestamp }.thenBy { it.id }).forEach { fill ->
            require(
                fill.quantity.isFinite() && fill.quantity > 0.0 &&
                    fill.quoteQuantity.isFinite() && fill.quoteQuantity >= 0.0 &&
                    fill.commission.isFinite() && fill.commission >= 0.0,
            ) { "Binance returned an invalid trade fill; position data was not calculated." }

            if (fill.isBuyer) {
                val acquired = fill.quantity - if (fill.commissionAsset.equals(baseAsset, true)) fill.commission else 0.0
                val spent = fill.quoteQuantity + if (fill.commissionAsset.equals(quoteAsset, true)) fill.commission else 0.0
                require(acquired > 0.0) { "A buy commission exceeds the filled quantity." }
                openQuantity += acquired
                costBasis += spent
            } else {
                val sold = fill.quantity + if (fill.commissionAsset.equals(baseAsset, true)) fill.commission else 0.0
                if (openQuantity > 0.0) {
                    val consumed = minOf(sold, openQuantity)
                    val averageCost = costBasis / openQuantity
                    openQuantity -= consumed
                    costBasis = (costBasis - averageCost * consumed).coerceAtLeast(0.0)
                }
            }
        }

        if (openQuantity <= POSITION_EPSILON) return null
        val entryPrice = costBasis / openQuantity
        val pnl = (currentPrice - entryPrice) * openQuantity
        return Position(
            id = symbol,
            symbol = symbol,
            quantity = openQuantity,
            entryPrice = entryPrice,
            currentPrice = currentPrice,
            pnl = pnl,
            pnlPercent = if (entryPrice > 0.0) (currentPrice - entryPrice) / entryPrice * 100.0 else 0.0,
        )
    }

    private const val POSITION_EPSILON = 1e-12
}

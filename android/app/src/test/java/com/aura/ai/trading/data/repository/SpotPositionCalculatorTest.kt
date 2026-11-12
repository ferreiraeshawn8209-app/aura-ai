package com.aura.ai.trading.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class SpotPositionCalculatorTest {
    @Test
    fun calculatesAverageEntryAndUnrealizedPnlAfterPartialSell() {
        val position = SpotPositionCalculator.calculate(
            symbol = "BTCUSDT",
            baseAsset = "BTC",
            quoteAsset = "USDT",
            fills = listOf(
                fill(id = 1, quantity = 1.0, quoteQuantity = 100.0, isBuyer = true, timestamp = 1),
                fill(id = 2, quantity = 1.0, quoteQuantity = 200.0, isBuyer = true, timestamp = 2),
                fill(id = 3, quantity = 0.5, quoteQuantity = 150.0, isBuyer = false, timestamp = 3),
            ),
            currentPrice = 180.0,
        )

        assertNotNull(position)
        assertEquals(1.5, position!!.quantity, 1e-10)
        assertEquals(150.0, position.entryPrice, 1e-10)
        assertEquals(45.0, position.pnl, 1e-10)
        assertEquals(20.0, position.pnlPercent, 1e-10)
    }

    @Test
    fun includesCommissionWhenItIsChargedInThePositionAssets() {
        val position = SpotPositionCalculator.calculate(
            symbol = "BTCUSDT",
            baseAsset = "BTC",
            quoteAsset = "USDT",
            fills = listOf(
                fill(id = 1, quantity = 1.0, quoteQuantity = 100.0, commission = 0.01, commissionAsset = "BTC", isBuyer = true),
                fill(id = 2, quantity = 0.1, quoteQuantity = 11.0, commission = 0.1, commissionAsset = "USDT", isBuyer = false),
            ),
            currentPrice = 110.0,
        )

        assertNotNull(position)
        assertEquals(0.89, position!!.quantity, 1e-10)
        assertEquals(100.0 / 0.99, position.entryPrice, 1e-10)
    }

    @Test
    fun returnsNoPositionWhenTheTradeHistoryClosesTheHolding() {
        val position = SpotPositionCalculator.calculate(
            symbol = "BTCUSDT",
            baseAsset = "BTC",
            quoteAsset = "USDT",
            fills = listOf(
                fill(id = 1, quantity = 1.0, quoteQuantity = 100.0, isBuyer = true),
                fill(id = 2, quantity = 1.0, quoteQuantity = 110.0, isBuyer = false),
            ),
            currentPrice = 120.0,
        )

        assertNull(position)
    }

    private fun fill(
        id: Long,
        quantity: Double,
        quoteQuantity: Double,
        commission: Double = 0.0,
        commissionAsset: String = "BNB",
        isBuyer: Boolean,
        timestamp: Long = id,
    ) = SpotTradeFill(id, quantity, quoteQuantity, commission, commissionAsset, isBuyer, timestamp)
}

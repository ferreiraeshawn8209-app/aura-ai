package com.aura.ai.ui.trading

import com.aura.ai.trading.data.repository.BinanceMarketStreamException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketStreamReconnectPolicyTest {
    @Test
    fun reconnectDelayDoublesAndCapsAtThirtySeconds() {
        assertEquals(1_000L, MarketStreamReconnectPolicy.delayMillis(0))
        assertEquals(2_000L, MarketStreamReconnectPolicy.delayMillis(1))
        assertEquals(4_000L, MarketStreamReconnectPolicy.delayMillis(2))
        assertEquals(16_000L, MarketStreamReconnectPolicy.delayMillis(4))
        assertEquals(30_000L, MarketStreamReconnectPolicy.delayMillis(5))
        assertEquals(30_000L, MarketStreamReconnectPolicy.delayMillis(20))
    }

    @Test
    fun onlyRetryableMarketStreamFailuresReconnect() {
        assertTrue(MarketStreamReconnectPolicy.shouldRetry(BinanceMarketStreamException("offline", retryable = true)))
        assertFalse(MarketStreamReconnectPolicy.shouldRetry(BinanceMarketStreamException("bad symbol", retryable = false)))
        assertFalse(MarketStreamReconnectPolicy.shouldRetry(IllegalArgumentException("invalid symbol")))
    }
}

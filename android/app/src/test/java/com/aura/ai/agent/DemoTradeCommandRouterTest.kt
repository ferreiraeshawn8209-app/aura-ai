package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DemoTradeCommandRouterTest {
    @Test
    fun routesOneExplicitDemoOrderAndNormalizesSymbolCase() {
        val step = DemoTradeCommandRouter.route("Please buy 0.001 btcusdt in demo")

        assertEquals("place_demo_trade", step?.tool)
        assertEquals(
            mapOf("symbol" to "BTCUSDT", "side" to "BUY", "quantity" to "0.001"),
            step?.args,
        )
    }

    @Test
    fun acceptsAQuantityLabelAndIntentPhrase() {
        val step = DemoTradeCommandRouter.route("I want to sell quantity: 0.25 ethusdt on Binance Demo")

        assertEquals(
            mapOf("symbol" to "ETHUSDT", "side" to "SELL", "quantity" to "0.25"),
            step?.args,
        )
    }

    @Test
    fun doesNotRouteUnspecifiedOrAmbiguousOrders() {
        assertNull(DemoTradeCommandRouter.route("Buy 0.001 BTCUSDT"))
        assertNull(DemoTradeCommandRouter.route("Buy 0.001 BTC in demo"))
        assertNull(DemoTradeCommandRouter.route("Buy BTCUSDT in demo"))
        assertNull(DemoTradeCommandRouter.route("Buy 0.001 BTCUSDT and sell 0.002 ETHUSDT in demo"))
    }

    @Test
    fun doesNotRouteQuestionsOrNegatedInstructions() {
        assertNull(DemoTradeCommandRouter.route("Can you buy 0.001 BTCUSDT in demo?"))
        assertNull(DemoTradeCommandRouter.route("Don't buy 0.001 BTCUSDT in demo"))
        assertNull(DemoTradeCommandRouter.route("Buy 0.001 BTCUSDT in demo, but don't submit the order"))
        assertNull(DemoTradeCommandRouter.route("Buy -0.001 BTCUSDT in demo"))
    }
}

package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DemoTradingBalanceCommandRouterTest {
    @Test
    fun routesExplicitDemoBalanceRequests() {
        val step = DemoTradingBalanceCommandRouter.route("Check my Binance demo balance")

        assertEquals("read_demo_trading_balances", step?.tool)
    }

    @Test
    fun doesNotRouteBankBalancesOrTradeRequestsToTheReadTool() {
        assertNull(DemoTradingBalanceCommandRouter.route("Show my FNB account balance"))
        assertNull(DemoTradingBalanceCommandRouter.route("Buy 0.001 BTC with my demo balance"))
    }
}

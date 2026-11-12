package com.aura.ai.agent

/** Deterministic read-only routing for explicit demo-account balance requests. */
internal object DemoTradingBalanceCommandRouter {
    private val readIntent = Regex("\\b(check|show|read|view|list|display|what|how much)\\b", RegexOption.IGNORE_CASE)
    private val balanceTerm = Regex("\\b(balance|balances|portfolio|account)\\b", RegexOption.IGNORE_CASE)
    private val demoContext = Regex("\\b(demo|binance|crypto|cryptocurrency|spot trading)\\b", RegexOption.IGNORE_CASE)
    private val tradeAction = Regex("\\b(buy|sell|place|execute)\\b", RegexOption.IGNORE_CASE)

    fun route(request: String): PlanStep? {
        val text = request.trim()
        if (!readIntent.containsMatchIn(text) || !balanceTerm.containsMatchIn(text)) return null
        if (!demoContext.containsMatchIn(text) || tradeAction.containsMatchIn(text)) return null
        return PlanStep(
            index = 0,
            description = "Read the Binance Spot Demo account balances",
            tool = "read_demo_trading_balances",
            verify = "The demo account returns current nonzero balances, or the tool reports a clear setup or API error",
        )
    }
}

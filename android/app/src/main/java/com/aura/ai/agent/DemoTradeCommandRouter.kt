package com.aura.ai.agent

/** Direct routing for one unmistakable, fully specified Binance demo order. */
internal object DemoTradeCommandRouter {
    private val demoContext = Regex("\\bdemo\\b", RegexOption.IGNORE_CASE)
    private val commandLead = Regex(
        "^(?:please\\s+)?(?:(?:buy|sell|place|make|execute|trade)\\b|i\\s+(?:want|need)\\s+to\\s+(?:buy|sell)\\b)",
        RegexOption.IGNORE_CASE,
    )
    private val negativeFollowUp = Regex(
        "\\b(?:don't|do not|never|won't|will not)\\b.{0,35}\\b(?:place|submit|execute|buy|sell|trade)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val sidePattern = Regex("\\b(buy|sell)\\b", RegexOption.IGNORE_CASE)
    private val symbolPattern = Regex("(?<![A-Za-z0-9])[A-Za-z0-9]{5,20}(?![A-Za-z0-9])")
    private val quantityPattern = Regex("(?<![A-Za-z0-9.])[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?![A-Za-z0-9.])")
    private val reservedWords = setOf(
        "ORDER", "MARKET", "DEMO", "BINANCE", "SPOT", "BUY", "SELL", "TRADE",
        "PLEASE", "EXECUTE", "PLACE", "MAKE", "QUANTITY", "AMOUNT",
    )

    fun route(request: String): PlanStep? {
        val text = request.trim()
        if (!demoContext.containsMatchIn(text) || !commandLead.containsMatchIn(text)) return null
        if (text.endsWith('?') || negativeFollowUp.containsMatchIn(text)) return null

        val sides = sidePattern.findAll(text).toList()
        if (sides.size != 1) return null
        val symbols = symbolPattern.findAll(text)
            .map { it.value.uppercase() }
            .filter { symbol -> symbol.any(Char::isLetter) && symbol !in reservedWords }
            .distinct()
            .toList()
        val quantities = quantityPattern.findAll(text).toList()
        if (symbols.size != 1 || quantities.size != 1) return null

        val side = sides.single().value.uppercase()
        val symbol = symbols.single()
        val quantity = quantities.single().value
        val parsedQuantity = quantity.toDoubleOrNull() ?: return null
        if (!parsedQuantity.isFinite() || parsedQuantity <= 0.0) return null

        return PlanStep(
            index = 0,
            description = "Place the explicitly requested Binance Spot Demo $side order for $quantity $symbol",
            tool = "place_demo_trade",
            args = mapOf("symbol" to symbol, "side" to side, "quantity" to quantity),
            verify = "Binance Spot Demo returns an order ID, status, and execution details; unfilled statuses are reported accurately",
        )
    }
}

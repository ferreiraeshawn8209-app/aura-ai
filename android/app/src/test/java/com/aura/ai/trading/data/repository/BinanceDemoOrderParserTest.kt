package com.aura.ai.trading.data.repository

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BinanceDemoOrderParserTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parsesFilledOrderAndComputesAverageFillPrice() {
        val receipt = BinanceDemoOrderParser.parse(
            json,
            """{"symbol":"BTCUSDT","orderId":42,"status":"FILLED","executedQty":"0.002","cummulativeQuoteQty":"120.5","transactTime":1}""",
        )

        assertEquals("42", receipt.orderId)
        assertEquals("FILLED", receipt.status)
        assertEquals(0.002, receipt.executedQuantity, 0.0)
        assertEquals(120.5, receipt.cumulativeQuoteQuantity, 0.0)
        assertEquals(60_250.0, receipt.averageFillPrice!!, 0.0)
        assertTrue(receipt.acceptedOrFilled)
    }

    @Test
    fun preservesUnfilledStatusWithoutInventingAveragePrice() {
        val receipt = BinanceDemoOrderParser.parse(
            json,
            """{"orderId":43,"status":"EXPIRED","executedQty":"0","cummulativeQuoteQty":"0"}""",
        )

        assertEquals("EXPIRED", receipt.status)
        assertNull(receipt.averageFillPrice)
        assertFalse(receipt.acceptedOrFilled)
    }

    @Test
    fun rejectsIncompleteOrInvalidExchangeResponses() {
        assertThrows(IllegalArgumentException::class.java) {
            BinanceDemoOrderParser.parse(json, """{"orderId":0,"status":"FILLED"}""")
        }
        assertThrows(IllegalStateException::class.java) {
            BinanceDemoOrderParser.parse(
                json,
                """{"orderId":44,"status":"FILLED","executedQty":"NaN","cummulativeQuoteQty":"1"}""",
            )
        }
    }
}

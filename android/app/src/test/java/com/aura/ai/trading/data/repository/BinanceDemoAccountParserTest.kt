package com.aura.ai.trading.data.repository

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BinanceDemoAccountParserTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parsesNonzeroBalancesAndOmitsZeroAssets() {
        val balances = BinanceDemoAccountParser.parse(
            json,
            """{"balances":[{"asset":"USDT","free":"25.5","locked":"1.5"},{"asset":"BTC","free":"0","locked":"0"}]}""",
        )

        assertEquals(1, balances.size)
        assertEquals("USDT", balances.single().asset)
        assertEquals(25.5, balances.single().free, 0.0)
        assertEquals(1.5, balances.single().locked, 0.0)
        assertEquals(27.0, balances.single().total, 0.0)
    }

    @Test
    fun rejectsInvalidBalancesInsteadOfDisplayingFabricatedValues() {
        assertThrows(IllegalStateException::class.java) {
            BinanceDemoAccountParser.parse(
                json,
                """{"balances":[{"asset":"BTC","free":"NaN","locked":"0"}]}""",
            )
        }
    }

    @Test
    fun signsRequestsWithHmacSha256() {
        val signature = BinanceRequestSigner.hmacSha256(
            secret = "key",
            payload = "The quick brown fox jumps over the lazy dog",
        )

        assertEquals("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8", signature)
    }

    @Test
    fun unknownOrderOutcomesTellTheUserToCheckHistoryBeforeRetrying() {
        assertEquals(
            "Temporary exchange error Order status may be unknown; refresh order history before retrying.",
            BinanceOrderFailurePolicy.httpMessage(503, "Temporary exchange error"),
        )
        assertEquals(
            "Invalid quantity",
            BinanceOrderFailurePolicy.httpMessage(400, "Invalid quantity"),
        )
        assertTrue(BinanceOrderFailurePolicy.connectionMessage.contains("refresh order history before retrying"))
    }
}

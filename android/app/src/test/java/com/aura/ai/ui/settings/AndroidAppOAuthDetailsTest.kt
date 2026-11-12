package com.aura.ai.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidAppOAuthDetailsTest {
    @Test
    fun `sha1 bytes are displayed as uppercase colon separated hex`() {
        assertEquals(
            "00:0A:FF",
            AndroidAppOAuthDetails.formatSha1Fingerprint(byteArrayOf(0x00, 0x0A, 0xFF.toByte())),
        )
    }
}

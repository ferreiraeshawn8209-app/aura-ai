package com.aura.ai.agent.tool

import java.net.InetAddress
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PublicWebAddressPolicyTest {
    @Test
    fun `allows public unicast addresses`() {
        assertTrue(PublicWebAddressPolicy.isPublicAddress(InetAddress.getByName("8.8.8.8")))
        assertTrue(PublicWebAddressPolicy.isPublicAddress(InetAddress.getByName("2001:4860:4860::8888")))
    }

    @Test
    fun `blocks private shared reserved and loopback addresses`() {
        listOf(
            "10.0.0.3",
            "172.20.1.2",
            "192.168.1.20",
            "100.64.0.1",
            "192.0.2.4",
            "198.18.0.1",
            "127.0.0.1",
            "::1",
            "fc00::1",
        ).forEach { host ->
            assertFalse(PublicWebAddressPolicy.isPublicAddress(InetAddress.getByName(host)), host)
        }
    }

    @Test
    fun `allows relative redirect to same public https host`() {
        val destination = PublicWebAddressPolicy.resolvePublicHttpsRedirect(
            "https://8.8.8.8/start".toHttpUrl(),
            "/final?page=1",
        )

        assertEquals("https://8.8.8.8/final?page=1", destination?.url.toString())
        assertTrue(destination!!.addresses.all(PublicWebAddressPolicy::isPublicAddress))
    }

    @Test
    fun `blocks redirects to private insecure nonstandard and credentialed destinations`() {
        val base = "https://8.8.8.8/start".toHttpUrl()
        listOf(
            "https://127.0.0.1/admin",
            "http://9.9.9.9/",
            "https://9.9.9.9:8443/",
            "https://user:pass@9.9.9.9/",
        ).forEach { location ->
            assertNull(PublicWebAddressPolicy.resolvePublicHttpsRedirect(base, location), location)
        }
    }
}

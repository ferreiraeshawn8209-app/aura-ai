package com.aura.ai.dj.remote

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VirtualDjHostTest {
    @Test
    fun `allows private LAN addresses and local hostnames`() {
        assertTrue(VirtualDjHost.isAllowed("192.168.1.25"))
        assertTrue(VirtualDjHost.isAllowed("10.0.0.2"))
        assertTrue(VirtualDjHost.isAllowed("172.20.4.9"))
        assertTrue(VirtualDjHost.isAllowed("shawn-pc.local"))
    }

    @Test
    fun `blocks public addresses and localhost`() {
        assertFalse(VirtualDjHost.isAllowed("8.8.8.8"))
        assertFalse(VirtualDjHost.isAllowed("127.0.0.1"))
        assertFalse(VirtualDjHost.isAllowed("localhost"))
        assertFalse(VirtualDjHost.isAllowed("https://example.com"))
    }
}

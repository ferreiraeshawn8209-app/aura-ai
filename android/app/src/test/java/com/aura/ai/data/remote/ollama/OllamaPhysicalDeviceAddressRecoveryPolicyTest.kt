package com.aura.ai.data.remote.ollama

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OllamaPhysicalDeviceAddressRecoveryPolicyTest {
    @Test
    fun staleEmulatorAddressRecoversToPcWifiAddressWhenNoSavedLanAddressExists() {
        val recovery = OllamaPhysicalDeviceAddressRecoveryPolicy.recover(
            rawCurrentUrl = "http://10.0.2.2:11434",
            lastLanBaseUrl = null,
            isAndroidEmulator = false,
        )

        assertEquals(
            OllamaPhysicalDeviceAddressRecoveryPolicy.Recovery(
                baseUrl = OllamaPhysicalDeviceAddressRecoveryPolicy.DEFAULT_LAN_OLLAMA_URL,
                useAdbTunnel = false,
                rememberedLanUrl = "",
            ),
            recovery,
        )
    }

    @Test
    fun staleAddressPrefersThePreviouslyWorkingPcWifiAddress() {
        val recovery = OllamaPhysicalDeviceAddressRecoveryPolicy.recover(
            rawCurrentUrl = "http://0.0.0.0:11434",
            lastLanBaseUrl = "192.168.8.22:11435",
            isAndroidEmulator = false,
        )

        assertEquals(
            OllamaPhysicalDeviceAddressRecoveryPolicy.Recovery(
                baseUrl = "http://192.168.8.22:11435",
                useAdbTunnel = false,
                rememberedLanUrl = "http://192.168.8.22:11435",
            ),
            recovery,
        )
    }

    @Test
    fun explicitAdbTunnelAndValidPhysicalAddressAreNotRewritten() {
        assertNull(
            OllamaPhysicalDeviceAddressRecoveryPolicy.recover(
                rawCurrentUrl = OllamaPhysicalDeviceAddressRecoveryPolicy.ADB_TUNNEL_URL,
                lastLanBaseUrl = null,
                isAndroidEmulator = false,
                adbTunnelEnabled = true,
            ),
        )
        assertNull(
            OllamaPhysicalDeviceAddressRecoveryPolicy.recover(
                rawCurrentUrl = "http://192.168.8.16:11435",
                lastLanBaseUrl = null,
                isAndroidEmulator = false,
            ),
        )
    }
}

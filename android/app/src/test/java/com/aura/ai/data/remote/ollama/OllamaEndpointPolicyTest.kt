package com.aura.ai.data.remote.ollama

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OllamaEndpointPolicyTest {
    @Test
    fun addsHttpAndRemovesTrailingSlashFromServerAddress() {
        assertEquals(
            OllamaEndpointValidation.Valid("http://192.168.1.20:11434"),
            OllamaEndpointPolicy.validate(" 192.168.1.20:11434/ "),
        )
    }

    @Test
    fun addsOllamaPortWhenOnlyThePcAddressIsEntered() {
        assertEquals(
            OllamaEndpointValidation.Valid("http://192.168.1.20:11434"),
            OllamaEndpointPolicy.validate("192.168.1.20"),
        )
    }

    @Test
    fun refusesPublicHostsBecauseOllamaHasNoSignIn() {
        listOf(
            "https://ollama.example:11434",
            "https://ollama.example",
            "http://203.0.113.10:11434",
        ).forEach { address ->
            val result = OllamaEndpointPolicy.validate(address)

            assertTrue("$address should be refused", result is OllamaEndpointValidation.Invalid)
            assertTrue((result as OllamaEndpointValidation.Invalid).message.contains("public Ollama server"))
        }
    }

    @Test
    fun acceptsPrivateLanAndTailscaleAddresses() {
        listOf(
            "http://192.168.1.20:11434",
            "http://10.1.2.3:11434",
            "http://172.16.5.4:11434",
            "http://100.101.102.103:11434",
            "https://192.168.1.20:11434",
        ).forEach { address ->
            assertEquals(OllamaEndpointValidation.Valid(address), OllamaEndpointPolicy.validate(address))
        }
    }

    @Test
    fun explainsThatWildcardListenAddressCannotBeUsedAsDestination() {
        val result = OllamaEndpointPolicy.validate("http://0.0.0.0:11434")

        assertTrue(result is OllamaEndpointValidation.Invalid)
        assertTrue((result as OllamaEndpointValidation.Invalid).message.contains("PC's Wi-Fi IP address"))
    }

    @Test
    fun rejectsDeviceLoopbackAsThePcAddress() {
        listOf("http://localhost:11434", "http://127.0.0.1:11434").forEach { address ->
            val result = OllamaEndpointPolicy.validate(address)

            assertTrue(result is OllamaEndpointValidation.Invalid)
            assertTrue((result as OllamaEndpointValidation.Invalid).message.contains("points back to this device"))
        }
    }

    @Test
    fun acceptsLoopbackOnlyWhenTheAdbReverseTunnelIsEnabled() {
        listOf("http://localhost:11434", "http://127.0.0.1:11434").forEach { address ->
            assertTrue(OllamaEndpointPolicy.validate(address) is OllamaEndpointValidation.Invalid)
            assertEquals(
                OllamaEndpointValidation.Valid(address),
                OllamaEndpointPolicy.validate(address, allowLoopbackForAdbTunnel = true),
            )
        }
    }

    @Test
    fun explainsEmulatorOnlyAddressOnPhysicalPhoneAndAcceptsItInEmulator() {
        val physicalDevice = OllamaEndpointPolicy.validate("http://10.0.2.2:11434")
        assertTrue(physicalDevice is OllamaEndpointValidation.Invalid)
        assertTrue((physicalDevice as OllamaEndpointValidation.Invalid).message.contains("only works in an Android emulator"))

        assertEquals(
            OllamaEndpointValidation.Valid("http://10.0.2.2:11434"),
            OllamaEndpointPolicy.validate("http://10.0.2.2:11434", isAndroidEmulator = true),
        )
    }

    @Test
    fun rejectsApiPathBecauseAuraAddsIt() {
        val result = OllamaEndpointPolicy.validate("http://192.168.1.20:11434/api")

        assertTrue(result is OllamaEndpointValidation.Invalid)
        assertTrue((result as OllamaEndpointValidation.Invalid).message.contains("Aura adds /api"))
    }

    @Test
    fun rejectsCredentialsAndQueryParametersInTheEndpoint() {
        listOf(
            "http://user:password@192.168.1.20:11434",
            "http://192.168.1.20:11434?token=secret",
        ).forEach { address ->
            assertTrue(OllamaEndpointPolicy.validate(address) is OllamaEndpointValidation.Invalid)
        }
    }

    @Test
    fun rejectsInvalidOrMissingHostAndPort() {
        listOf("", "https://", "http://192.168.1.20:70000").forEach { address ->
            assertTrue("$address should be rejected", OllamaEndpointPolicy.validate(address) is OllamaEndpointValidation.Invalid)
        }
    }

    @Test
    fun recoversSavedEmulatorAddressToRememberedPcLanAddressOnPhysicalPhone() {
        assertEquals(
            OllamaPhysicalDeviceAddressRecoveryPolicy.Recovery(
                baseUrl = "http://192.168.8.10:11435",
                useAdbTunnel = false,
                rememberedLanUrl = "http://192.168.8.10:11435",
            ),
            OllamaPhysicalDeviceAddressRecoveryPolicy.recover(
                rawCurrentUrl = "http://10.0.2.2:11434",
                lastLanBaseUrl = "192.168.8.10:11435",
                isAndroidEmulator = false,
            ),
        )
    }

    @Test
    fun recoversBadPhysicalPhoneAddressToDefaultPcLanAddressWhenNoUsableLanAddressIsSaved() {
        assertEquals(
            OllamaPhysicalDeviceAddressRecoveryPolicy.Recovery(
                baseUrl = OllamaPhysicalDeviceAddressRecoveryPolicy.DEFAULT_LAN_OLLAMA_URL,
                useAdbTunnel = false,
                rememberedLanUrl = "",
            ),
            OllamaPhysicalDeviceAddressRecoveryPolicy.recover(
                rawCurrentUrl = "http://0.0.0.0:11434",
                lastLanBaseUrl = "http://10.0.2.2:11434",
                isAndroidEmulator = false,
            ),
        )
    }

    @Test
    fun doesNotRewriteEmulatorAddressWhenRunningInsideAnEmulator() {
        assertEquals(
            null,
            OllamaPhysicalDeviceAddressRecoveryPolicy.recover(
                rawCurrentUrl = "http://10.0.2.2:11434",
                lastLanBaseUrl = null,
                isAndroidEmulator = true,
            ),
        )
    }

    @Test
    fun preservesAnExplicitAdbTunnelAddress() {
        assertEquals(
            null,
            OllamaPhysicalDeviceAddressRecoveryPolicy.recover(
                rawCurrentUrl = OllamaPhysicalDeviceAddressRecoveryPolicy.ADB_TUNNEL_URL,
                lastLanBaseUrl = "http://192.168.8.10:11435",
                isAndroidEmulator = false,
                adbTunnelEnabled = true,
            ),
        )
    }
}

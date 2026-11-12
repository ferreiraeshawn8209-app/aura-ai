package com.aura.ai.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class T1000SettingsDefaultsTest {
    @Test
    fun freshSettingsPreferLocalOllamaWithTheLightweightInstalledQwenModel() {
        val settings = T1000Settings()

        assertEquals(AiProvider.OLLAMA, settings.aiProvider)
        assertEquals(T1000Settings.DEFAULT_OLLAMA_MODEL, settings.selectedModel)
        assertEquals("qwen3:1.7b", settings.selectedModel)
        assertEquals("https://openrouter.ai/api/v1", settings.cloudBaseUrl)
        assertTrue(settings.cloudModel.isBlank())
    }

    @Test
    fun newPhoneSettingsUseTheAuraPcModelPort() {
        assertEquals("http://192.168.8.18:11435", T1000Settings.DEFAULT_OLLAMA_URL)
        assertEquals(T1000Settings.DEFAULT_OLLAMA_URL, T1000Settings().ollamaBaseUrl)
    }

    @Test
    fun migratesThePreviousAuraPcDefaultToTheCurrentPcAddress() {
        assertEquals(
            T1000Settings.DEFAULT_OLLAMA_URL,
            T1000Settings.savedOllamaUrlOrDefault("http://192.168.8.16:11435"),
        )
    }

    @Test
    fun freshSettingsSelectTheAustrianDeepMaleVoiceDesignByDefault() {
        assertEquals("cinematic", T1000Settings().austrianVoiceDesignStyleId)
    }

    @Test
    fun preservesAnExplicitEmulatorOllamaAddressAcrossSettingsReloads() {
        assertEquals(
            T1000Settings.EMULATOR_OLLAMA_URL,
            T1000Settings.savedOllamaUrlOrDefault(
                T1000Settings.EMULATOR_OLLAMA_URL,
                isAndroidEmulator = true,
            ),
        )
        assertEquals(
            T1000Settings.DEFAULT_OLLAMA_URL,
            T1000Settings.savedOllamaUrlOrDefault(null),
        )
    }

    @Test
    fun repairsEmulatorOnlyAndWildcardAddressesSavedOnPhysicalPhones() {
        assertEquals(
            T1000Settings.DEFAULT_OLLAMA_URL,
            T1000Settings.savedOllamaUrlOrDefault(T1000Settings.EMULATOR_OLLAMA_URL),
        )
        assertEquals(
            T1000Settings.DEFAULT_OLLAMA_URL,
            T1000Settings.savedOllamaUrlOrDefault("http://0.0.0.0:11434"),
        )
        assertEquals(
            T1000Settings.DEFAULT_OLLAMA_URL,
            T1000Settings.savedOllamaUrlOrDefault("0.0.0.0:11434"),
        )
    }

    @Test
    fun repairsWildcardAddressToEmulatorHostInAnAndroidEmulator() {
        assertEquals(
            T1000Settings.EMULATOR_OLLAMA_URL,
            T1000Settings.savedOllamaUrlOrDefault("http://0.0.0.0:11434", isAndroidEmulator = true),
        )
    }

    @Test
    fun preservesOtherSavedOllamaAddressesIncludingAdbLoopback() {
        assertEquals(
            "http://192.168.8.22:11434",
            T1000Settings.savedOllamaUrlOrDefault("http://192.168.8.22:11434"),
        )
        assertEquals(
            "http://127.0.0.1:11434",
            T1000Settings.savedOllamaUrlOrDefault("http://127.0.0.1:11434"),
        )
    }
}

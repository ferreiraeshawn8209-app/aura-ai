package com.aura.ai.data.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalOllamaSettingsUpdateTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun selectingAnInstalledModelPersistsLocalProviderModelAndDiscoveredAddressTogether() = runBlocking {
        val file = temporaryFolder.newFile("settings.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
            store.edit { preferences ->
                LocalOllamaSettingsUpdate.apply(
                    preferences = preferences,
                    model = " qwen3:4b-q4_K_M ",
                    baseUrl = " http://192.168.8.16:11434/ ",
                )
            }

            val saved = store.data.first()
            assertEquals("qwen3:4b-q4_K_M", saved[SettingsRepository.Keys.MODEL])
            assertEquals("http://192.168.8.16:11434", saved[SettingsRepository.Keys.BASE_URL])
            assertEquals("http://192.168.8.16:11434", saved[SettingsRepository.Keys.LAST_LAN_BASE_URL])
            assertEquals(AiProvider.OLLAMA.name, saved[SettingsRepository.Keys.PROVIDER])
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun selectingThroughAdbTunnelKeepsThePreviouslySavedPcWifiAddress() = runBlocking {
        val file = temporaryFolder.newFile("settings.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
            store.edit { preferences ->
                preferences[SettingsRepository.Keys.LAST_LAN_BASE_URL] = "http://192.168.8.44:11434"
                LocalOllamaSettingsUpdate.apply(
                    preferences = preferences,
                    model = "qwen3:1.7b",
                    baseUrl = "http://127.0.0.1:11434",
                )
            }

            val saved = store.data.first()
            assertEquals("http://127.0.0.1:11434", saved[SettingsRepository.Keys.BASE_URL])
            assertEquals("http://192.168.8.44:11434", saved[SettingsRepository.Keys.LAST_LAN_BASE_URL])
            assertEquals(
                "http://192.168.8.44:11434",
                OllamaLanAddressPolicy.restore(
                    savedLastLanUrl = saved[SettingsRepository.Keys.LAST_LAN_BASE_URL],
                    savedCurrentUrl = saved[SettingsRepository.Keys.BASE_URL],
                ),
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun restoredLanAddressMigratesThePreviousAuraPcDefault() {
        assertEquals(
            T1000Settings.DEFAULT_OLLAMA_URL,
            OllamaLanAddressPolicy.restore(
                savedLastLanUrl = "http://192.168.8.16:11435",
                savedCurrentUrl = "http://192.168.8.16:11435",
            ),
        )
    }
}

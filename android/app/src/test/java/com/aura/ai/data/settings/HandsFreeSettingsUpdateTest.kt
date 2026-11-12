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

class HandsFreeSettingsUpdateTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun enablingHandsFreeAtomicallyEnablesSpokenRepliesFromAnyEntryPoint() = runBlocking {
        val file = temporaryFolder.newFolder("datastore")
            .toPath()
            .resolve("handsfree.preferences_pb")
            .toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
            store.edit { preferences ->
                preferences[SettingsRepository.Keys.VOICE] = false
                HandsFreeSettingsUpdate.apply(preferences, enabled = true)
            }

            val saved = store.data.first()
            assertEquals(true, saved[WAKE_WORD_ENABLED_KEY])
            assertEquals(true, saved[SettingsRepository.Keys.VOICE])
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun disablingHandsFreeDoesNotChangeTheSeparateSpokenReplyPreference() = runBlocking {
        val file = temporaryFolder.newFolder("datastore")
            .toPath()
            .resolve("handsfree.preferences_pb")
            .toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
            store.edit { preferences ->
                preferences[SettingsRepository.Keys.VOICE] = false
                HandsFreeSettingsUpdate.apply(preferences, enabled = false)
            }

            val saved = store.data.first()
            assertEquals(false, saved[WAKE_WORD_ENABLED_KEY])
            assertEquals(false, saved[SettingsRepository.Keys.VOICE])
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun spokenRepliesCannotBeDisabledWhileTheWakeListenerIsEnabled() = runBlocking {
        val file = temporaryFolder.newFolder("datastore")
            .toPath()
            .resolve("handsfree.preferences_pb")
            .toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
            store.edit { preferences ->
                preferences[WAKE_WORD_ENABLED_KEY] = true
                preferences[SettingsRepository.Keys.VOICE] = true
                HandsFreeSettingsUpdate.setVoiceReplies(preferences, enabled = false)
            }

            assertEquals(true, store.data.first()[SettingsRepository.Keys.VOICE])
        } finally {
            scope.cancel()
        }
    }
}

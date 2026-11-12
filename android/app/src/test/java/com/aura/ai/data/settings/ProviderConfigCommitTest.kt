package com.aura.ai.data.settings

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ProviderConfigCommitTest {
    @Test
    fun persistsSecretBeforeSelectingItsProvider() = runTest {
        val steps = mutableListOf<String>()

        ProviderConfigCommit.save(
            apiKey = "  api-key  ",
            saveSecret = { steps.add("secret:$it") },
            saveConfiguration = { steps.add("provider") },
        )

        assertEquals(listOf("secret:api-key", "provider"), steps)
    }

    @Test
    fun keyStorageFailureLeavesProviderConfigurationUntouched() = runTest {
        val steps = mutableListOf<String>()
        val expected = IllegalStateException("secure storage unavailable")

        val actual = runCatching {
            ProviderConfigCommit.save(
                apiKey = "api-key",
                saveSecret = {
                    steps.add("secret")
                    throw expected
                },
                saveConfiguration = { steps.add("provider") },
            )
        }.exceptionOrNull()

        assertSame(expected, actual)
        assertEquals(listOf("secret"), steps)
    }

    @Test
    fun blankKeyKeepsTheExistingSecretAndStillSavesProviderSettings() = runTest {
        val steps = mutableListOf<String>()

        ProviderConfigCommit.save(
            apiKey = "  ",
            saveSecret = { steps.add("secret:$it") },
            saveConfiguration = { steps.add("provider") },
        )

        assertEquals(listOf("provider"), steps)
    }
}

package com.aura.ai.data.remote

import com.aura.ai.data.remote.ollama.ChatChunk
import com.aura.ai.data.remote.ollama.OllamaError
import com.aura.ai.data.remote.ollama.OllamaRepository
import com.aura.ai.data.settings.AiProvider
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class ProviderChatRouterTest {
    @Test
    fun fallsBackToTheSavedCloudProviderWhenTheLocalServerDoesNotExposeTheSelectedModel() = runTest {
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val settings = mock<SettingsRepository>()
        whenever(settings.hasOllamaCloudApiKey()).thenReturn(false)
        whenever(settings.hasCloudApiKey()).thenReturn(true)
        whenever(
            ollama.chat(
                model = eq("qwen3:1.7b"),
                messages = any(),
                temperature = eq(0.4),
                timeoutSeconds = eq(45),
                numCtx = eq(8192),
                numPredict = anyOrNull(),
                hostedCloud = eq(false),
            ),
        ).thenReturn(flowOf(ChatChunk.Error(OllamaError.ModelNotFound("qwen3:1.7b"))))
        whenever(
            cloud.chat(
                model = eq("openrouter/example"),
                messages = eq(listOf("user" to "Check this")),
                temperature = eq(0.4),
                timeoutSeconds = eq(120),
                maxTokens = anyOrNull(),
            ),
        ).thenReturn(flowOf(ChatChunk.Delta("cloud answer"), ChatChunk.Done(2)))

        val result = ProviderChatRouter(ollama, cloud, settings).complete(
            config = T1000Settings(
                aiProvider = AiProvider.OLLAMA,
                selectedModel = "qwen3:1.7b",
                cloudModel = "openrouter/example",
            ),
            messages = listOf("user" to "Check this"),
            temperature = 0.4,
            timeoutSeconds = 120,
        )

        assertEquals("cloud answer", result.text)
        assertEquals(AiProvider.OPENAI_COMPATIBLE, result.provider)
        verify(ollama, times(1)).chat(any(), any(), any(), any(), any(), anyOrNull(), anyOrNull())
        verify(cloud, times(1)).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun allowsColdLocalModelStartBeforeUsingConfiguredBackup() = runTest {
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val settings = mock<SettingsRepository>()
        whenever(settings.hasOllamaCloudApiKey()).thenReturn(false)
        whenever(settings.hasCloudApiKey()).thenReturn(true)
        whenever(
            ollama.chat(
                model = eq("qwen3:1.7b"),
                messages = any(),
                temperature = eq(0.4),
                timeoutSeconds = eq(45),
                numCtx = eq(8192),
                numPredict = anyOrNull(),
                hostedCloud = eq(false),
            ),
        ).thenReturn(flowOf(ChatChunk.Error(OllamaError.Timeout(45))))
        whenever(
            cloud.chat(
                model = eq("openrouter/example"),
                messages = eq(listOf("user" to "Check this")),
                temperature = eq(0.4),
                timeoutSeconds = eq(120),
                maxTokens = anyOrNull(),
            ),
        ).thenReturn(flowOf(ChatChunk.Delta("cloud answer"), ChatChunk.Done(2)))

        val result = ProviderChatRouter(ollama, cloud, settings).complete(
            config = T1000Settings(
                aiProvider = AiProvider.OLLAMA,
                selectedModel = "qwen3:1.7b",
                cloudModel = "openrouter/example",
            ),
            messages = listOf("user" to "Check this"),
            temperature = 0.4,
            timeoutSeconds = 120,
        )

        assertEquals("cloud answer", result.text)
        assertEquals(AiProvider.OPENAI_COMPATIBLE, result.provider)
    }

    @Test
    fun handsFreeAllowsColdLocalStartupBeforeConfiguredCloudFallback() = runTest {
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val settings = mock<SettingsRepository>()
        whenever(settings.hasOllamaCloudApiKey()).thenReturn(false)
        whenever(settings.hasCloudApiKey()).thenReturn(true)
        whenever(
            ollama.chat(
                model = eq("qwen3:1.7b"),
                messages = any(),
                temperature = eq(0.4),
                timeoutSeconds = eq(30),
                numCtx = eq(2048),
                numPredict = anyOrNull(),
                hostedCloud = eq(false),
            ),
        ).thenReturn(flowOf(ChatChunk.Error(OllamaError.Timeout(30))))
        whenever(
            cloud.chat(
                model = eq("openrouter/example"),
                messages = eq(listOf("user" to "Check this")),
                temperature = eq(0.4),
                timeoutSeconds = eq(30),
                maxTokens = anyOrNull(),
            ),
        ).thenReturn(flowOf(ChatChunk.Delta("cloud answer"), ChatChunk.Done(2)))

        val result = ProviderChatRouter(ollama, cloud, settings).complete(
            config = T1000Settings(
                aiProvider = AiProvider.OLLAMA,
                selectedModel = "qwen3:1.7b",
                cloudModel = "openrouter/example",
            ),
            messages = listOf("user" to "Check this"),
            temperature = 0.4,
            timeoutSeconds = 120,
            voiceMode = true,
            numCtx = 2048,
        )

        assertEquals("cloud answer", result.text)
        assertEquals(AiProvider.OPENAI_COMPATIBLE, result.provider)
        verify(ollama, times(1)).chat(any(), any(), any(), eq(30), any(), anyOrNull(), anyOrNull())
        verify(cloud, times(1)).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun keepsConfiguredTimeoutWhenNoBackupProviderIsAvailable() = runTest {
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val settings = mock<SettingsRepository>()
        whenever(settings.hasOllamaCloudApiKey()).thenReturn(false)
        whenever(settings.hasCloudApiKey()).thenReturn(false)
        whenever(
            ollama.chat(
                model = eq("qwen3:1.7b"),
                messages = any(),
                temperature = eq(0.4),
                timeoutSeconds = eq(120),
                numCtx = eq(8192),
                numPredict = anyOrNull(),
                hostedCloud = eq(false),
            ),
        ).thenReturn(flowOf(ChatChunk.Delta("local answer"), ChatChunk.Done(2)))

        val result = ProviderChatRouter(ollama, cloud, settings).complete(
            config = T1000Settings(aiProvider = AiProvider.OLLAMA, selectedModel = "qwen3:1.7b"),
            messages = listOf("user" to "Check this"),
            temperature = 0.4,
            timeoutSeconds = 120,
        )

        assertEquals("local answer", result.text)
        assertEquals(AiProvider.OLLAMA, result.provider)
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun capsLocalOnlyHandsFreeRequestsAtSixtySeconds() = runTest {
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val settings = mock<SettingsRepository>()
        whenever(settings.hasOllamaCloudApiKey()).thenReturn(false)
        whenever(settings.hasCloudApiKey()).thenReturn(false)
        whenever(
            ollama.chat(
                model = eq("qwen3:1.7b"),
                messages = any(),
                temperature = eq(0.4),
                timeoutSeconds = eq(60),
                numCtx = eq(2048),
                numPredict = anyOrNull(),
                hostedCloud = eq(false),
            ),
        ).thenReturn(flowOf(ChatChunk.Delta("local voice answer"), ChatChunk.Done(3)))

        val result = ProviderChatRouter(ollama, cloud, settings).complete(
            config = T1000Settings(aiProvider = AiProvider.OLLAMA, selectedModel = "qwen3:1.7b"),
            messages = listOf("user" to "What time is it?"),
            temperature = 0.4,
            timeoutSeconds = 120,
            voiceMode = true,
            numCtx = 2048,
        )

        assertEquals("local voice answer", result.text)
        assertEquals(AiProvider.OLLAMA, result.provider)
        verify(ollama, times(1)).chat(any(), any(), any(), eq(60), any(), anyOrNull(), anyOrNull())
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun discardsPartialLocalAnswerBeforeReturningConfiguredCloudFallback() = runTest {
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val settings = mock<SettingsRepository>()
        whenever(settings.hasOllamaCloudApiKey()).thenReturn(false)
        whenever(settings.hasCloudApiKey()).thenReturn(true)
        whenever(
            ollama.chat(
                model = eq("qwen3:1.7b"),
                messages = any(),
                temperature = eq(0.4),
                timeoutSeconds = eq(25),
                numCtx = eq(8192),
                numPredict = anyOrNull(),
                hostedCloud = eq(false),
            ),
        ).thenReturn(
            flowOf(
                ChatChunk.Delta("partial local answer"),
                ChatChunk.Error(OllamaError.Timeout(25)),
            ),
        )
        whenever(
            cloud.chat(
                model = eq("openrouter/example"),
                messages = eq(listOf("user" to "Check this")),
                temperature = eq(0.4),
                timeoutSeconds = eq(25),
                maxTokens = anyOrNull(),
            ),
        ).thenReturn(flowOf(ChatChunk.Delta("cloud answer"), ChatChunk.Done(2)))

        val visibleAnswer = StringBuilder()
        val fallbackEvents = mutableListOf<String>()
        val router = ProviderChatRouter(ollama, cloud, settings)
        val result = router.complete(
            config = T1000Settings(
                aiProvider = AiProvider.OLLAMA,
                selectedModel = "qwen3:1.7b",
                cloudModel = "openrouter/example",
            ),
            messages = listOf("user" to "Check this"),
            temperature = 0.4,
            timeoutSeconds = 25,
            onToken = { visibleAnswer.append(it) },
            onDiscardPartial = { visibleAnswer.clear() },
            onFallback = { from, to, _ -> fallbackEvents += "${from.provider}->${to.provider}" },
        )

        assertEquals("cloud answer", result.text)
        assertEquals(AiProvider.OPENAI_COMPATIBLE, result.provider)
        assertEquals("cloud answer", visibleAnswer.toString())
        assertEquals(listOf("OLLAMA->OPENAI_COMPATIBLE"), fallbackEvents)
    }

    @Test
    fun skipsRecentlyUnreachableLocalRouteOnTheNextRequest() = runTest {
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val settings = mock<SettingsRepository>()
        whenever(settings.hasOllamaCloudApiKey()).thenReturn(false)
        whenever(settings.hasCloudApiKey()).thenReturn(true)
        whenever(
            ollama.chat(
                model = eq("qwen3:1.7b"),
                messages = any(),
                temperature = eq(0.4),
                timeoutSeconds = eq(45),
                numCtx = eq(8192),
                numPredict = anyOrNull(),
                hostedCloud = eq(false),
            ),
        ).thenReturn(flowOf(ChatChunk.Error(OllamaError.Unreachable("192.168.8.16:11434", "refused"))))
        whenever(
            cloud.chat(
                model = eq("openrouter/example"),
                messages = eq(listOf("user" to "Check this")),
                temperature = eq(0.4),
                timeoutSeconds = eq(120),
                maxTokens = anyOrNull(),
            ),
        ).thenReturn(flowOf(ChatChunk.Delta("cloud answer"), ChatChunk.Done(2)))

        val router = ProviderChatRouter(ollama, cloud, settings)
        val fallbackEvents = mutableListOf<String>()
        val config = T1000Settings(
            aiProvider = AiProvider.OLLAMA,
            selectedModel = "qwen3:1.7b",
            cloudModel = "openrouter/example",
        )
        repeat(2) {
            val result = router.complete(
                config = config,
                messages = listOf("user" to "Check this"),
                temperature = 0.4,
                timeoutSeconds = 120,
                onFallback = { from, to, reason ->
                    fallbackEvents += "${from.provider}->${to.provider}:$reason"
                },
            )
            assertEquals("cloud answer", result.text)
            assertEquals(AiProvider.OPENAI_COMPATIBLE, result.provider)
        }

        verify(ollama, times(1)).chat(
            model = eq("qwen3:1.7b"),
            messages = any(),
            temperature = eq(0.4),
            timeoutSeconds = eq(45),
            numCtx = eq(8192),
            numPredict = anyOrNull(),
            hostedCloud = eq(false),
        )
        assertEquals(2, fallbackEvents.size)
        assertTrue(fallbackEvents.last().contains(ProviderFailureCooldown.COOLDOWN_MESSAGE))
        verify(cloud, times(2)).chat(any(), any(), any(), any(), anyOrNull())
    }

    @Test
    fun disabledAutomaticFallbackDoesNotCallAConfiguredCloudProvider() = runTest {
        val ollama = mock<OllamaRepository>()
        val cloud = mock<CloudChatRepository>()
        val settings = mock<SettingsRepository>()
        whenever(settings.hasOllamaCloudApiKey()).thenReturn(false)
        whenever(settings.hasCloudApiKey()).thenReturn(true)
        whenever(
            ollama.chat(
                model = eq("qwen3:1.7b"),
                messages = any(),
                temperature = eq(0.4),
                timeoutSeconds = eq(25),
                numCtx = eq(8192),
                numPredict = anyOrNull(),
                hostedCloud = eq(false),
            ),
        ).thenReturn(flowOf(ChatChunk.Error(OllamaError.Timeout(25))))

        val router = ProviderChatRouter(ollama, cloud, settings)
        var failureMessage: String? = null
        try {
            router.complete(
                config = T1000Settings(
                    aiProvider = AiProvider.OLLAMA,
                    selectedModel = "qwen3:1.7b",
                    cloudModel = "openrouter/example",
                    automaticProviderFallback = false,
                ),
                messages = listOf("user" to "Check this"),
                temperature = 0.4,
                timeoutSeconds = 25,
            )
        } catch (failure: IllegalStateException) {
            failureMessage = failure.message
        }
        assertEquals(
            "The model request timed out after 25s. Raise the request timeout in Settings or try again.",
            failureMessage,
        )
        verify(cloud, never()).chat(any(), any(), any(), any(), anyOrNull())
    }
}

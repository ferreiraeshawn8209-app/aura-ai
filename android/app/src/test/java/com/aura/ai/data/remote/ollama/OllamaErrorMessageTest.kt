package com.aura.ai.data.remote.ollama

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OllamaErrorMessageTest {
    @Test
    fun unreachableGuidanceDoesNotTellUsersToStartASecondServer() {
        val message = OllamaError.Unreachable(
            host = "http://192.168.8.18:11434",
            cause = "connection refused",
        ).message

        assertTrue(message.contains("http://192.168.8.18:11434"))
        assertTrue(message.contains("same Wi-Fi"))
        assertTrue(message.contains("port is already in use"))
        assertTrue(message.contains("don't start another"))
        assertFalse(message.contains("Is `ollama serve` running"))
        assertTrue(message.contains("connection refused"))
    }

    @Test
    fun missingModelGuidanceChecksServerVisibilityBeforeRedownloading() {
        val message = OllamaError.ModelNotFound("qwen3:4b-q4_K_M").message

        assertTrue(message.contains("isn't available from this Ollama server"))
        assertTrue(message.contains("Refresh the model list in Aura Settings"))
        assertTrue(message.contains("Ollama > Settings > Model location"))
        assertTrue(message.contains("%USERPROFILE%\\.ollama\\models"))
        assertTrue(message.contains("Quit and reopen the existing Ollama tray app"))
        assertTrue(message.contains("do not start a second server"))
        assertFalse(message.contains("ollama pull"))
    }

    @Test
    fun missingCloudModelGuidanceDoesNotMentionTheLocalWindowsModelFolder() {
        val message = OllamaError.ModelNotFound("gemma4:31b", hostedCloud = true).message

        assertTrue(message.contains("Ollama Cloud model \"gemma4:31b\" isn't available"))
        assertTrue(message.contains("Aura Settings > Ollama Gemma 4 Cloud"))
        assertFalse(message.contains("Model location"))
        assertFalse(message.contains("%USERPROFILE%"))
        assertFalse(message.contains("do not start a second server"))
    }
}

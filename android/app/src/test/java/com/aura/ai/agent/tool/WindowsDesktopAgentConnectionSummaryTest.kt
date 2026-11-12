package com.aura.ai.agent.tool

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowsDesktopAgentConnectionSummaryTest {
    @Test
    fun connectionReportsSavedPcModelsAndHowToExposeThemToThePhone() {
        val summary = WindowsDesktopAgentConnectionSummary.format(
            appCount = 12,
            windowCount = 3,
            savedOllamaModels = listOf("qwen3:1.7b", "qwen3:4b-q4_K_M"),
        )

        assertTrue(summary.contains("Found 12 Start-menu apps and 3 open windows"))
        assertTrue(summary.contains("Saved Ollama model files: qwen3:1.7b, qwen3:4b-q4_K_M"))
        assertTrue(summary.contains("not exposed to the phone yet"))
        assertTrue(summary.contains("Start local server on paired PC"))
    }

    @Test
    fun connectionClearlyReportsWhenNoSavedPcModelsWereFound() {
        val summary = WindowsDesktopAgentConnectionSummary.format(
            appCount = 0,
            windowCount = 0,
            savedOllamaModels = emptyList(),
        )

        assertTrue(summary.contains("Connected to Aura on this PC"))
        assertTrue(summary.contains("No saved Ollama model files were found"))
        assertFalse(summary.contains("Start local server on paired PC"))
    }

    @Test
    fun olderPcAppWithoutSavedModelFieldDoesNotClaimThatModelsAreMissing() {
        val summary = WindowsDesktopAgentConnectionSummary.format(
            appCount = 0,
            windowCount = 0,
            savedOllamaModels = null,
        )

        assertTrue(summary.contains("Saved-model status isn't available from this PC app version yet"))
        assertFalse(summary.contains("No saved Ollama model files were found"))
    }
}

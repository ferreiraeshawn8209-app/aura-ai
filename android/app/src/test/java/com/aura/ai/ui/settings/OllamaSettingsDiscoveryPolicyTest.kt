package com.aura.ai.ui.settings

import com.aura.ai.data.remote.ollama.OllamaModel
import com.aura.ai.data.settings.AiProvider
import com.aura.ai.data.settings.PreferredLocalModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OllamaSettingsDiscoveryPolicyTest {
    @Test
    fun pairingTheDefaultPcMovesLocalOllamaToThePairedAddress() {
        assertEquals(
            "http://192.168.8.23:11435",
            PairedPcOllamaAddressPolicy.updatedUrl(
                currentOllamaUrl = "http://192.168.8.18:11435",
                previousPcHost = "",
                pairedPcHost = "192.168.8.23",
            ),
        )
    }

    @Test
    fun rePairingAfterThePcAddressChangesUpdatesTheLocalOllamaHost() {
        assertEquals(
            "http://192.168.8.23:11435",
            PairedPcOllamaAddressPolicy.updatedUrl(
                currentOllamaUrl = "http://192.168.8.18:11435",
                previousPcHost = "192.168.8.18",
                pairedPcHost = "192.168.8.23",
            ),
        )
    }

    @Test
    fun pairingDoesNotOverwriteAnExplicitDifferentOllamaServer() {
        assertEquals(
            null,
            PairedPcOllamaAddressPolicy.updatedUrl(
                currentOllamaUrl = "http://192.168.8.50:11434",
                previousPcHost = "192.168.8.18",
                pairedPcHost = "192.168.8.23",
            ),
        )
    }

    @Test
    fun pairingDoesNotSetOllamaToAPublicAddress() {
        assertEquals(
            null,
            PairedPcOllamaAddressPolicy.updatedUrl(
                currentOllamaUrl = "http://192.168.8.18:11435",
                previousPcHost = null,
                pairedPcHost = "203.0.113.10",
            ),
        )
    }

    @Test
    fun modelRefreshKeepsAChoiceThatIsStillInstalled() {
        val models = listOf(OllamaModel("qwen3:1.7b"), OllamaModel("qwen3:4b-q4_K_M"))

        assertEquals("qwen3:4b-q4_K_M", OllamaModelSelectionPolicy.resolve(models, "qwen3:4b-q4_K_M"))
    }

    @Test
    fun modelRefreshMapsTheShortQwenNameToTheInstalledQuantizedModel() {
        val models = listOf(OllamaModel("qwen3:1.7b"), OllamaModel("qwen3:4b-q4_K_M"))

        assertEquals("qwen3:4b-q4_K_M", OllamaModelSelectionPolicy.resolve(models, " qwen3:4b "))
    }

    @Test
    fun connectionCheckRecognizesTheShortQwenAliasAsInstalled() {
        val models = listOf(OllamaModel("qwen3:1.7b"), OllamaModel("qwen3:4b-q4_K_M"))

        assertTrue(OllamaModelSelectionPolicy.isAvailable(models, " qwen3:4b "))
    }

    @Test
    fun connectionCheckDoesNotTreatAnotherInstalledModelAsTheSelectedModel() {
        val models = listOf(OllamaModel("qwen3:1.7b"))

        assertFalse(OllamaModelSelectionPolicy.isAvailable(models, "qwen3:4b"))
    }

    @Test
    fun modelRefreshDoesNotSubstituteAnotherInstalledModelForAMissingChoice() {
        val models = listOf(OllamaModel("qwen3:4b-q4_K_M"), OllamaModel("qwen3:1.7b"))

        assertEquals(null, OllamaModelSelectionPolicy.resolve(models, "removed-model"))
    }

    @Test
    fun modelRefreshPrefersWizardLmWhenNothingWasSaved() {
        val models = listOf(OllamaModel("qwen3:1.7b"), OllamaModel(PreferredLocalModel.TAG))

        assertEquals(PreferredLocalModel.TAG, OllamaModelSelectionPolicy.resolve(models, null))
    }

    @Test
    fun modelRefreshKeepsADeliberateChoiceOverThePreferredModel() {
        val models = listOf(OllamaModel("qwen3:1.7b"), OllamaModel(PreferredLocalModel.TAG))

        assertEquals("qwen3:1.7b", OllamaModelSelectionPolicy.resolve(models, "qwen3:1.7b"))
    }

    @Test
    fun missingPreferredModelIsNamedAndAuraSaysItDidNotSwitch() {
        val message = OllamaLocalChatStatusPolicy.missingModelMessage(
            baseUrl = "http://192.168.8.18:11434",
            selectedModel = PreferredLocalModel.TAG,
            installedModels = listOf("qwen3:1.7b", "qwen3:4b-q4_K_M"),
        )

        assertTrue(message.contains("did not list the saved model ${PreferredLocalModel.TAG}"))
        assertTrue(message.contains("The PC lists: qwen3:1.7b, qwen3:4b-q4_K_M."))
        assertTrue(message.contains(PreferredLocalModel.DISPLAY_NAME))
        assertTrue(message.contains("did not switch models on its own"))
        assertFalse(message.contains("switched to the installed"))
    }

    @Test
    fun modelRefreshFallsBackToFirstInstalledModelWhenQwenIsMissing() {
        val models = listOf(OllamaModel("llama3.2"), OllamaModel("mistral"))

        assertEquals("llama3.2", OllamaModelSelectionPolicy.resolve(models, null))
    }

    @Test
    fun localSettingsNameTheModelThatChatWillUse() {
        assertEquals(
            "Local chat is set to use qwen3:1.7b on your PC.",
            OllamaLocalChatStatusPolicy.message(
                AiProvider.OLLAMA,
                listOf(OllamaModel("qwen3:1.7b"), OllamaModel("qwen3:4b-q4_K_M")),
                "qwen3:1.7b",
            ),
        )
    }

    @Test
    fun localSettingsAskForAChoiceWhenTheInstalledListHasNoSelection() {
        assertEquals(
            "Choose an installed model above to use local chat on your PC.",
            OllamaLocalChatStatusPolicy.message(
                AiProvider.OLLAMA,
                listOf(OllamaModel("qwen3:1.7b")),
                null,
            ),
        )
    }

    @Test
    fun missingLocalModelExplainsHowToExposeExistingPcModels() {
        val message = OllamaLocalChatStatusPolicy.missingModelMessage(
            baseUrl = "http://192.168.8.23:11434",
            selectedModel = "qwen3:4b",
        )

        assertTrue(message.contains("Aura reached Ollama at http://192.168.8.23:11434"))
        assertTrue(message.contains("did not list the saved model qwen3:4b"))
        assertTrue(message.contains("%USERPROFILE%\\.ollama\\models"))
        assertTrue(message.contains("Ollama > Settings > Model location"))
        assertTrue(message.contains("Quit and reopen the existing Ollama tray app"))
        assertTrue(message.contains("Start local server on paired PC"))
        assertTrue(message.contains("Aura did not delete the model files"))
    }

    @Test
    fun emptyLocalModelListExplainsSetupWithoutClaimingThePcHasNoModelFiles() {
        val message = OllamaLocalChatStatusPolicy.missingModelMessage(
            baseUrl = "http://192.168.8.23:11435",
            selectedModel = null,
        )

        assertTrue(message.contains("returned an empty model list"))
        assertTrue(message.contains("%USERPROFILE%\\.ollama\\models"))
        assertTrue(message.contains("Ollama > Settings > Model location"))
        assertTrue(message.contains("Start local server on paired PC"))
        assertTrue(message.contains("Aura did not delete the model files"))
        assertFalse(message.contains("no models are installed"))
    }

    @Test
    fun cloudProviderDoesNotClaimThatLocalChatIsActive() {
        assertEquals(
            null,
            OllamaLocalChatStatusPolicy.message(
                AiProvider.OPENAI_COMPATIBLE,
                listOf(OllamaModel("qwen3:1.7b")),
                "qwen3:1.7b",
            ),
        )
    }

    @Test
    fun emptyModelListDoesNotChooseAModel() {
        assertEquals(null, OllamaModelSelectionPolicy.resolve(emptyList(), null))
    }

    @Test
    fun emptyModelSectionPointsToTheDetailedLocationStepsWithoutStartingAnotherServer() {
        val message = OllamaEmptyModelListMessagePolicy.modelSectionHint()

        assertTrue(message.contains("Model Location guidance above"))
        assertTrue(message.contains("tap Refresh"))
        assertTrue(message.contains("don't download them again"))
        assertFalse(message.contains("start_phone_ollama.ps1"))
    }

    @Test
    fun emptyLiveModelListGivesWindowsModelLocationAndSafeRestartSteps() {
        val message = OllamaEmptyModelListMessagePolicy.message()

        assertTrue(message.contains("empty model list"))
        assertTrue(message.contains("Ollama > Settings > Model location"))
        assertTrue(message.contains("%USERPROFILE%\\.ollama\\models"))
        assertTrue(message.contains("Quit and reopen the existing Ollama tray app"))
        assertTrue(message.contains("do not start a second server"))
        assertTrue(message.contains("tap Refresh"))
        assertTrue(message.contains("download a model from this screen"))
        assertFalse(message.contains("no models are installed"))
    }

    @Test
    fun emptyLanFallbackModelListPreservesTheConnectionRecoveryContext() {
        val message = OllamaEmptyModelListMessagePolicy.message(usedLanFallback = true)

        assertTrue(message.startsWith("The ADB tunnel wasn't available"))
        assertTrue(message.contains("Ollama > Settings > Model location"))
        assertFalse(message.contains("no models are installed"))
    }

    @Test
    fun emptyAlternatePortModelListReportsTheReachableServerAndModelLocationHint() {
        val message = OllamaEmptyModelListMessagePolicy.message(usedAlternateLocalPort = true)

        assertTrue(message.startsWith("Aura reached Ollama on its alternate local port"))
        assertTrue(message.contains("Ollama > Settings > Model location"))
        assertTrue(message.contains("Quit and reopen the existing Ollama tray app"))
    }

    @Test
    fun offlineModelListStillShowsTheSavedSelectionWithoutOpeningTheInstaller() {
        assertEquals("qwen3:1.7b", OllamaSavedModelDisplayPolicy.savedModelNotListed("qwen3:1.7b", emptyList()))
        assertFalse(OllamaSavedModelDisplayPolicy.shouldExpandInstaller(emptyList(), "qwen3:1.7b"))
    }

    @Test
    fun liveModelListHidesSavedSelectionWarningAndFreshSetupShowsInstaller() {
        assertEquals(
            null,
            OllamaSavedModelDisplayPolicy.savedModelNotListed(
                "qwen3:1.7b",
                listOf(OllamaModel("Qwen3:1.7B")),
            ),
        )
        assertTrue(OllamaSavedModelDisplayPolicy.shouldExpandInstaller(emptyList(), null))
    }

    @Test
    fun staleAdbTunnelCanFallBackToLastKnownPcWifiAddress() {
        assertEquals(
            "http://192.168.8.16:11434",
            OllamaLanFallbackPolicy.fallbackUrl(
                currentUrl = "http://127.0.0.1:11434",
                lastLanUrl = "http://192.168.8.16:11434",
                adbTunnelEnabled = true,
            ),
        )
    }

    @Test
    fun lanFallbackIsNotUsedWhenAdbTunnelIsOffOrAddressIsAlreadyLan() {
        assertEquals(
            null,
            OllamaLanFallbackPolicy.fallbackUrl(
                currentUrl = "http://127.0.0.1:11434",
                lastLanUrl = "http://192.168.8.16:11434",
                adbTunnelEnabled = false,
            ),
        )
        assertEquals(
            null,
            OllamaLanFallbackPolicy.fallbackUrl(
                currentUrl = "http://192.168.8.16:11434",
                lastLanUrl = "http://192.168.8.16:11434",
                adbTunnelEnabled = true,
            ),
        )
    }

    @Test
    fun lanFallbackCannotPointBackToLoopback() {
        assertEquals(
            null,
            OllamaLanFallbackPolicy.fallbackUrl(
                currentUrl = "http://127.0.0.1:11434",
                lastLanUrl = "http://localhost:11434",
                adbTunnelEnabled = true,
            ),
        )
    }

    @Test
    fun failedTunnelCanFallBackToReachablePcBeforeAnyModelIsInstalled() {
        assertTrue(OllamaLanFallbackPolicy.shouldPersistFallback(currentRouteFailed = true, fallbackModelCount = 0))
    }

    @Test
    fun workingTunnelIsKeptWhenLanFallbackAlsoHasNoModels() {
        assertFalse(OllamaLanFallbackPolicy.shouldPersistFallback(currentRouteFailed = false, fallbackModelCount = 0))
    }

    @Test
    fun lanFallbackWithInstalledModelsCanReplaceAnEmptyTunnel() {
        assertTrue(OllamaLanFallbackPolicy.shouldPersistFallback(currentRouteFailed = false, fallbackModelCount = 1))
    }

    @Test
    fun savedLocalProviderRefreshesOnInitialSettingsLoad() {
        assertTrue(OllamaSettingsDiscoveryPolicy.shouldAutoDiscover(AiProvider.OLLAMA, isInitialSettingsEmission = true))
    }

    @Test
    fun switchingToLocalProviderUsesTheOrderedConnectionFlowInsteadOfBackgroundDiscovery() {
        assertFalse(OllamaSettingsDiscoveryPolicy.shouldAutoDiscover(AiProvider.OLLAMA, isInitialSettingsEmission = false))
    }

    @Test
    fun choosingLocalBeforeInitialSettingsLoadDoesNotStartACompetingDiscovery() {
        assertFalse(
            OllamaSettingsDiscoveryPolicy.shouldAutoDiscover(
                AiProvider.OLLAMA,
                isInitialSettingsEmission = true,
                localProviderSelectionInitiated = true,
            ),
        )
    }

    @Test
    fun cloudProvidersDoNotTriggerLocalModelDiscovery() {
        assertFalse(OllamaSettingsDiscoveryPolicy.shouldAutoDiscover(AiProvider.OPENAI_COMPATIBLE, isInitialSettingsEmission = true))
        assertFalse(OllamaSettingsDiscoveryPolicy.shouldAutoDiscover(AiProvider.OLLAMA_CLOUD, isInitialSettingsEmission = true))
    }

    @Test
    fun savedLocalModelRefreshesWhenACloudProviderIsActive() {
        assertTrue(
            OllamaSettingsDiscoveryPolicy.shouldAutoDiscover(
                provider = AiProvider.OLLAMA_CLOUD,
                isInitialSettingsEmission = true,
                hasSavedLocalModel = true,
            ),
        )
    }

    @Test
    fun cloudProviderWithoutSavedLocalModelDoesNotDiscoverOllama() {
        assertFalse(
            OllamaSettingsDiscoveryPolicy.shouldAutoDiscover(
                provider = AiProvider.OLLAMA_CLOUD,
                isInitialSettingsEmission = true,
                hasSavedLocalModel = false,
            ),
        )
    }

    @Test
    fun newerLocalSettingsRequestMakesOlderResultsStale() {
        val requests = OllamaSettingsRequestTracker()
        val older = requests.begin()
        val newer = requests.begin()

        assertFalse(requests.isCurrent(older))
        assertTrue(requests.isCurrent(newer))
    }

    @Test
    fun editingTheServerAddressInvalidatesInFlightResults() {
        val requests = OllamaSettingsRequestTracker()
        val pending = requests.begin()

        requests.invalidate()

        assertFalse(requests.isCurrent(pending))
    }
}

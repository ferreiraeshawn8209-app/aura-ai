package com.aura.ai.ui.settings

import android.content.Context
import android.os.Build
import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aura.ai.data.local.dao.MessageDao
import com.aura.ai.data.local.dao.TaskHistoryDao
import com.aura.ai.data.remote.CloudChatRepository
import com.aura.ai.data.remote.CloudModelOption
import com.aura.ai.data.remote.ollama.ChatChunk
import com.aura.ai.data.remote.ollama.OllamaChatMessage
import com.aura.ai.data.remote.ollama.OllamaEndpointPolicy
import com.aura.ai.data.remote.ollama.OllamaEndpointValidation
import com.aura.ai.data.remote.ollama.OllamaModel
import com.aura.ai.data.remote.ollama.OllamaModelPullNamePolicy
import com.aura.ai.data.remote.ollama.OllamaLocalPortFallbackPolicy
import com.aura.ai.data.remote.ollama.OllamaPhysicalDeviceAddressRecoveryPolicy
import com.aura.ai.data.remote.ollama.OllamaPullProgress
import com.aura.ai.data.remote.ollama.OllamaRepository
import com.aura.ai.data.remote.ollama.OllamaResult
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import com.aura.ai.coding.data.repository.GitHubCodingRepository
import com.aura.ai.agent.tool.WindowsDesktopAgentClient
import com.aura.ai.dj.remote.VirtualDjHost
import com.aura.ai.voice.WakeWordService
import com.aura.ai.voice.Speaker
import com.aura.ai.voice.ElevenLabsSpeechService
import com.aura.ai.voice.ElevenLabsVoiceSelectionPolicy
import com.aura.ai.voice.ElevenLabsVoiceDesignPreview
import com.aura.ai.voice.AustrianVoiceDesignStyle
import com.aura.ai.voice.AustrianVoiceStyleSelectionPolicy
import com.aura.ai.voice.SpeechVoiceOption
import com.aura.ai.voice.SpeechVoicePresetPolicy
import com.aura.ai.voice.SpeechVoiceGenderOverridePolicy
import com.aura.ai.voice.SpeechVoiceGenderPolicy
import com.aura.ai.voice.state.VoiceState
import com.aura.ai.voice.state.VoiceStateManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

private const val SELECTED_AUSTRIAN_PREVIEW_ID = "TqK0pPhqb2Kaoa1VWUMI"

data class ConnectionUiState(
    val testing: Boolean = false,
    val discovering: Boolean = false,
    val connected: Boolean? = null,
    val serverVersion: String? = null,
    val models: List<OllamaModel> = emptyList(),
    val message: String? = null,
    val testingLocalModelReply: Boolean = false,
    val localModelReplyTestMessage: String? = null,
    val localModelReplyTestIsError: Boolean = false,
    val urlDraft: String = T1000Settings.DEFAULT_OLLAMA_URL,
    val modelPullDraft: String = "qwen3:1.7b",
    val pullingModel: String? = null,
    val modelPullStatus: String? = null,
    val modelPullTotalBytes: Long = 0L,
    val modelPullCompletedBytes: Long = 0L,
    val modelPullMessage: String? = null,
    val modelPullMessageIsError: Boolean = false,
    val adbTunnelEnabled: Boolean = false,
    val cloudUrlDraft: String = T1000Settings.DEFAULT_CLOUD_URL,
    val cloudModelDraft: String = "",
    val cloudModels: List<CloudModelOption> = emptyList(),
    val loadingCloudModels: Boolean = false,
    val cloudModelsMessage: String? = null,
    val cloudKeyDraft: String = "",
    val cloudKeyConfigured: Boolean = false,
    val cloudMessage: String? = null,
    val savingCloud: Boolean = false,
    val testingCloud: Boolean = false,
    val ollamaCloudModelDraft: String = T1000Settings.DEFAULT_OLLAMA_CLOUD_MODEL,
    val ollamaCloudKeyDraft: String = "",
    val ollamaCloudKeyConfigured: Boolean = false,
    val ollamaCloudMessage: String? = null,
    val savingOllamaCloud: Boolean = false,
    val githubTokenDraft: String = "",
    val githubConnectedAs: String? = null,
    val githubTokenConfigured: Boolean = false,
    val githubRepositoryDraft: String = "",
    val connectingGitHub: Boolean = false,
    val githubMessage: String? = null,
    val gmailAccessConfigured: Boolean = false,
    val connectingGmail: Boolean = false,
    val gmailMessage: String? = null,
    val gmailSendAccessConfigured: Boolean = false,
    val connectingGmailSend: Boolean = false,
    val gmailSendMessage: String? = null,
    val gmailPackageName: String = "",
    val gmailSigningSha1: String? = null,
    val windowsAgentHostDraft: String = "",
    val windowsAgentPortDraft: String = "3002",
    val windowsAgentTokenDraft: String = "",
    val windowsAgentTokenConfigured: Boolean = false,
    val testingWindowsAgent: Boolean = false,
    val startingLocalOllama: Boolean = false,
    val windowsAgentMessage: String? = null,
)

private fun String.isAdbLoopbackAddress(): Boolean = runCatching {
    java.net.URI(this).host?.trim('[', ']')?.lowercase() in setOf("localhost", "127.0.0.1", "::1")
}.getOrDefault(false)

data class LocalHistoryUiState(
    val chatMessageCount: Int = 0,
    val taskRunCount: Int = 0,
    val clearing: Boolean = false,
    val message: String? = null,
)

data class ElevenLabsVoiceUiState(
    val apiKeyDraft: String = "",
    val keyConfigured: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    val designPreviews: List<ElevenLabsVoiceDesignPreview> = emptyList(),
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val ollama: OllamaRepository,
    private val cloud: CloudChatRepository,
    private val github: GitHubCodingRepository,
    private val windowsAgent: WindowsDesktopAgentClient,
    private val messages: MessageDao,
    private val taskHistory: TaskHistoryDao,
    private val speaker: Speaker,
    private val elevenLabsSpeech: ElevenLabsSpeechService,
    @ApplicationContext private val context: Context,
    private val voiceStateManager: VoiceStateManager = VoiceStateManager(),
) : ViewModel() {

    private var lastLanOllamaUrl = T1000Settings.DEFAULT_OLLAMA_URL

    val settingsState: StateFlow<T1000Settings> =
        settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), T1000Settings())
    val speechError: StateFlow<String?> = speaker.error
    val voiceState: StateFlow<VoiceState> = voiceStateManager.currentState
    val voiceStateError: StateFlow<String?> = voiceStateManager.errorMessage
    private val _elevenLabsVoiceOptions = MutableStateFlow<List<SpeechVoiceOption>>(emptyList())
    val speechVoiceGenderOverrides: StateFlow<Map<String, String>> = settings.speechVoiceGenderOverrides
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    val speechVoices: StateFlow<List<SpeechVoiceOption>> = combine(
        speaker.availableVoices,
        _elevenLabsVoiceOptions,
        speechVoiceGenderOverrides,
    ) { deviceVoices, elevenLabsVoices, genderOverrides ->
        (deviceVoices + elevenLabsVoices)
            .map { SpeechVoiceGenderOverridePolicy.apply(it, genderOverrides) }
            .sortedWith(
            compareBy<SpeechVoiceOption> { if (it.id.isBlank()) -1 else voiceTypeOrder(it.gender) }
                .thenBy { it.label.lowercase(Locale.ROOT) },
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _elevenLabsUi = MutableStateFlow(ElevenLabsVoiceUiState())
    val elevenLabsUi: StateFlow<ElevenLabsVoiceUiState> = _elevenLabsUi.asStateFlow()

    private val _previewingVoiceId = MutableStateFlow<String?>(null)
    val previewingVoiceId: StateFlow<String?> = _previewingVoiceId.asStateFlow()

    private val _conn = MutableStateFlow(ConnectionUiState())
    val conn: StateFlow<ConnectionUiState> = _conn.asStateFlow()

    private var cloudModelDiscoveryJob: Job? = null
    private var cloudModelDiscoveryGeneration = 0
    private val ollamaSettingsRequestTracker = OllamaSettingsRequestTracker()
    private var ollamaConnectionTestJob: Job? = null
    private var ollamaModelDiscoveryJob: Job? = null
    private var ollamaModelPullJob: Job? = null
    private var ollamaModelPullGeneration = 0L
    private var localProviderSelectionInitiated = false
    private val _wakeWordMessage = MutableStateFlow<String?>(null)
    val wakeWordMessage: StateFlow<String?> = _wakeWordMessage.asStateFlow()

    private val _localHistory = MutableStateFlow(LocalHistoryUiState())
    val localHistory: StateFlow<LocalHistoryUiState> = _localHistory.asStateFlow()

    init {
        speaker.init()
        val elevenLabsKeyConfigured = settings.hasElevenLabsApiKey()
        _elevenLabsUi.update { it.copy(keyConfigured = elevenLabsKeyConfigured) }
        if (elevenLabsKeyConfigured) loadElevenLabsVoices()
        _conn.update {
            it.copy(
                gmailPackageName = context.packageName,
                gmailSigningSha1 = AndroidAppOAuthDetails.signingCertificateSha1(context),
            )
        }
        viewModelScope.launch {
            var isInitialSettingsEmission = true
            settings.settings.collect { s ->
                val recovery = if (isInitialSettingsEmission) {
                    OllamaPhysicalDeviceAddressRecoveryPolicy.recover(
                        rawCurrentUrl = s.ollamaBaseUrl,
                        lastLanBaseUrl = s.ollamaLastLanBaseUrl,
                        isAndroidEmulator = isAndroidEmulator(),
                        adbTunnelEnabled = s.ollamaBaseUrl.isAdbLoopbackAddress(),
                    )
                } else null
                val initialBaseUrl = recovery?.baseUrl ?: s.ollamaBaseUrl
                val usesAdbTunnel = recovery?.useAdbTunnel ?: initialBaseUrl.isAdbLoopbackAddress()
                lastLanOllamaUrl = recovery?.rememberedLanUrl ?: s.ollamaLastLanBaseUrl
                speaker.selectVoice(s.speechVoiceId)
                speaker.setSpeechRate(s.speechRatePercent)
                speaker.setSpeechPitch(s.speechPitchPercent)
                _conn.update {
                    it.copy(
                        // Hydrate editable fields once. DataStore emits the whole settings object
                        // for every preference change, so re-copying drafts here would erase text
                        // the user is currently editing in another field.
                        urlDraft = if (isInitialSettingsEmission) initialBaseUrl else it.urlDraft,
                        adbTunnelEnabled = if (isInitialSettingsEmission) usesAdbTunnel else it.adbTunnelEnabled,
                        cloudUrlDraft = if (isInitialSettingsEmission) s.cloudBaseUrl else it.cloudUrlDraft,
                        cloudModelDraft = if (isInitialSettingsEmission) s.cloudModel else it.cloudModelDraft,
                        ollamaCloudModelDraft = if (isInitialSettingsEmission) s.ollamaCloudModel else it.ollamaCloudModelDraft,
                        cloudKeyConfigured = settings.hasCloudApiKey(),
                        ollamaCloudKeyConfigured = settings.hasOllamaCloudApiKey(),
                        githubTokenConfigured = settings.hasGitHubToken(),
                        gmailAccessConfigured = settings.hasGmailAccessToken(),
                        gmailSendAccessConfigured = settings.hasGmailSendAccessToken(),
                        githubRepositoryDraft = if (isInitialSettingsEmission) s.githubBusinessRepository else it.githubRepositoryDraft,
                        windowsAgentHostDraft = if (isInitialSettingsEmission) s.windowsAgentHost else it.windowsAgentHostDraft,
                        windowsAgentPortDraft = if (isInitialSettingsEmission) s.windowsAgentPort.toString() else it.windowsAgentPortDraft,
                        windowsAgentTokenConfigured = settings.hasWindowsAgentToken(),
                    )
                }
                if (recovery != null) {
                    // Older releases could save an emulator, wildcard, or device-loopback address on a real phone.
                    // Replace it before initial model discovery so the working LAN or ADB route is tried.
                    settings.setBaseUrl(recovery.baseUrl)
                }
                if (OllamaSettingsDiscoveryPolicy.shouldAutoDiscover(
                        s.aiProvider,
                        isInitialSettingsEmission,
                        localProviderSelectionInitiated,
                        hasSavedLocalModel = !s.selectedModel.isNullOrBlank(),
                    )
                ) {
                    discoverModels()
                }
                isInitialSettingsEmission = false
            }
        }
        viewModelScope.launch {
            messages.observeCount().collect { count ->
                _localHistory.update { it.copy(chatMessageCount = count) }
            }
        }
        viewModelScope.launch {
            taskHistory.observeCount().collect { count ->
                _localHistory.update { it.copy(taskRunCount = count) }
            }
        }
    }

    fun onUrlDraftChange(value: String) {
        if (value != _conn.value.urlDraft) {
            cancelOllamaModelPull(message = null)
            cancelOllamaSettingsRequests()
        }
        _conn.update {
            it.copy(
                urlDraft = value,
                adbTunnelEnabled = it.adbTunnelEnabled && value.isAdbLoopbackAddress(),
                connected = null,
                serverVersion = null,
                models = emptyList(),
                message = null,
                modelPullStatus = null,
                modelPullTotalBytes = 0L,
                modelPullCompletedBytes = 0L,
                modelPullMessage = null,
            )
        }
    }

    fun setAdbTunnel(enabled: Boolean) {
        cancelOllamaModelPull(message = null)
        cancelOllamaSettingsRequests()
        val current = _conn.value
        if (enabled && !current.urlDraft.isAdbLoopbackAddress()) {
            lastLanOllamaUrl = current.urlDraft
            val lastLanUrl = current.urlDraft
            viewModelScope.launch { settings.rememberOllamaLanBaseUrl(lastLanUrl) }
        }
        val nextUrl = if (enabled) ADB_TUNNEL_OLLAMA_URL else lastLanOllamaUrl
        _conn.update {
            it.copy(
                adbTunnelEnabled = enabled,
                urlDraft = nextUrl,
                connected = null,
                serverVersion = null,
                models = emptyList(),
                message = if (enabled) {
                    "Run connect_phone_ollama.ps1 on the PC while the phone is connected to ADB, then tap Connect & test."
                } else null,
            )
        }
    }

    fun setOllamaModelKeptWarm(enabled: Boolean) {
        viewModelScope.launch { settings.setOllamaModelKeptWarm(enabled) }
    }

    fun onCloudUrlChange(value: String) {
        cloudModelDiscoveryGeneration++
        cloudModelDiscoveryJob?.cancel()
        _conn.update {
            it.copy(
                cloudUrlDraft = value,
                cloudModels = emptyList(),
                loadingCloudModels = false,
                cloudModelsMessage = null,
                cloudMessage = null,
            )
        }
    }
    fun onCloudModelChange(value: String) = _conn.update { it.copy(cloudModelDraft = value, cloudMessage = null) }
    fun onCloudKeyChange(value: String) {
        cloudModelDiscoveryGeneration++
        cloudModelDiscoveryJob?.cancel()
        _conn.update {
            it.copy(
                cloudKeyDraft = value,
                cloudModels = emptyList(),
                loadingCloudModels = false,
                cloudModelsMessage = null,
                cloudMessage = null,
            )
        }
    }
    fun onOllamaCloudModelChange(value: String) = _conn.update { it.copy(ollamaCloudModelDraft = value, ollamaCloudMessage = null) }
    fun onOllamaCloudKeyChange(value: String) = _conn.update { it.copy(ollamaCloudKeyDraft = value, ollamaCloudMessage = null) }
    fun onGitHubTokenChange(value: String) = _conn.update { it.copy(githubTokenDraft = value, githubMessage = null) }
    fun onGitHubRepositoryChange(value: String) = _conn.update { it.copy(githubRepositoryDraft = value, githubMessage = null) }

    fun onWindowsAgentHostChange(value: String) = _conn.update { it.copy(windowsAgentHostDraft = value, windowsAgentMessage = null) }
    fun onWindowsAgentPortChange(value: String) = _conn.update { it.copy(windowsAgentPortDraft = value.filter(Char::isDigit).take(5), windowsAgentMessage = null) }
    fun onWindowsAgentTokenChange(value: String) = _conn.update { it.copy(windowsAgentTokenDraft = value, windowsAgentMessage = null) }

    fun testWindowsAgentConnection() {
        val state = _conn.value
        if (state.testingWindowsAgent) return
        val host = state.windowsAgentHostDraft.trim()
        val port = state.windowsAgentPortDraft.toIntOrNull()
        val token = state.windowsAgentTokenDraft.trim().ifBlank { settings.windowsAgentToken().orEmpty() }
        if (!VirtualDjHost.isAllowed(host) || host.split('.').size != 4) {
            _conn.update { it.copy(windowsAgentMessage = "Enter the PC's private Wi-Fi IPv4 address, not localhost or a public address.") }
            return
        }
        if (port == null || port !in 1..65535) {
            _conn.update { it.copy(windowsAgentMessage = "Enter a valid Windows agent port.") }
            return
        }
        if (token.length !in 32..128 || token.any { it == '\r' || it == '\n' }) {
            _conn.update { it.copy(windowsAgentMessage = "Paste the pairing code shown in Aura on the PC.") }
            return
        }
        viewModelScope.launch {
            _conn.update { it.copy(testingWindowsAgent = true, windowsAgentMessage = null) }
            runCatching {
                val currentSettings = settings.settings.first()
                val pairedOllamaUrl = PairedPcOllamaAddressPolicy.updatedUrl(
                    currentOllamaUrl = currentSettings.ollamaBaseUrl,
                    previousPcHost = currentSettings.windowsAgentHost,
                    pairedPcHost = host,
                )
                val message = windowsAgent.testConnection(host, port, token).getOrThrow()
                settings.setWindowsAgentConnection(host, port)
                settings.saveWindowsAgentToken(token)
                message to pairedOllamaUrl
            }.fold(
                onSuccess = { (message, pairedOllamaUrl) ->
                    _conn.update {
                        it.copy(
                            testingWindowsAgent = false,
                            windowsAgentTokenDraft = "",
                            windowsAgentTokenConfigured = true,
                            windowsAgentMessage = buildString {
                                append(message)
                                append(" Pairing code saved encrypted on this phone.")
                                pairedOllamaUrl?.let { append(" Local Ollama address updated to $it.") }
                            },
                        )
                    }
                    if (pairedOllamaUrl != null) {
                        lastLanOllamaUrl = pairedOllamaUrl
                        _conn.update {
                            it.copy(
                                urlDraft = pairedOllamaUrl,
                                connected = null,
                                serverVersion = null,
                                models = emptyList(),
                                message = "Checking the paired PC's local Ollama server…",
                            )
                        }
                        saveUrlAndTest()
                    }
                },
                onFailure = { error ->
                    _conn.update {
                        it.copy(
                            testingWindowsAgent = false,
                            windowsAgentMessage = error.message ?: "Could not connect to Aura on the PC.",
                        )
                    }
                },
            )
        }
    }

    fun disconnectWindowsAgent() {
        settings.clearWindowsAgentToken()
        _conn.update {
            it.copy(
                windowsAgentTokenDraft = "",
                windowsAgentTokenConfigured = false,
                windowsAgentMessage = "PC pairing code removed from this phone.",
            )
        }
    }

    /** Starts the PC's phone-compatible Ollama server only after the user taps the Settings action. */
    fun startLocalOllamaOnPairedPc() {
        val state = _conn.value
        if (state.startingLocalOllama || state.testing || state.discovering || state.testingLocalModelReply) return
        val host = state.windowsAgentHostDraft.trim()
        val port = state.windowsAgentPortDraft.toIntOrNull()
        val token = settings.windowsAgentToken()?.trim().orEmpty()
        if (!VirtualDjHost.isAllowed(host) || host.split('.').size != 4) {
            _conn.update { it.copy(windowsAgentMessage = "Enter the PC's private Wi-Fi address and save its pairing first.") }
            return
        }
        if (port == null || port !in 1..65535) {
            _conn.update { it.copy(windowsAgentMessage = "Enter the PC app port and save its pairing first.") }
            return
        }
        if (!state.windowsAgentTokenConfigured || token.length !in 32..128) {
            _conn.update { it.copy(windowsAgentMessage = "Pair this phone with Aura on the PC first.") }
            return
        }

        viewModelScope.launch {
            _conn.update { it.copy(startingLocalOllama = true, windowsAgentMessage = null) }
            var returnedUrl: String? = null
            var helperReady = false
            try {
                val helper = windowsAgent.startLocalOllamaHelper(host, port, token).getOrThrow()
                val validation = OllamaEndpointPolicy.validate(helper.url, isAndroidEmulator = isAndroidEmulator())
                val url = (validation as? OllamaEndpointValidation.Valid)?.baseUrl
                    ?: error((validation as? OllamaEndpointValidation.Invalid)?.message ?: "The PC returned an invalid Ollama address.")
                returnedUrl = url
                helperReady = helper.ready

                // Preserve a usable address in the UI even if the following DataStore write fails.
                _conn.update {
                    it.copy(
                        urlDraft = url,
                        adbTunnelEnabled = false,
                        connected = if (helper.ready) null else it.connected,
                        serverVersion = null,
                        models = if (helper.ready) emptyList() else it.models,
                    )
                }
                settings.rememberOllamaLanBaseUrl(url)
                settings.setBaseUrl(url)
                lastLanOllamaUrl = url
                _conn.update {
                    it.copy(
                        startingLocalOllama = false,
                        message = if (helper.ready) "Local Ollama is ready. Checking the PC for installed models…" else "The PC opened the local Ollama window. Leave it open, then tap Connect & test when it is ready.",
                        windowsAgentMessage = if (helper.alreadyRunning) {
                            "Local Ollama is already running at $url."
                        } else {
                            "Started the local Ollama helper at $url. The model is not loaded until you chat or test it."
                        },
                    )
                }
                if (helper.ready) saveUrlAndTest()
            } catch (cancelled: CancellationException) {
                _conn.update { it.copy(startingLocalOllama = false) }
                throw cancelled
            } catch (error: Exception) {
                val url = returnedUrl
                _conn.update {
                    it.copy(
                        startingLocalOllama = false,
                        message = if (url != null) {
                            if (helperReady) "Local Ollama is reachable at $url, but Aura couldn't save the address. Tap Connect & test to retry."
                            else "Aura couldn't save the PC address. Leave the Ollama window open, then tap Connect & test to retry."
                        } else it.message,
                        windowsAgentMessage = if (url != null) {
                            "The local server is available at $url, but Aura couldn't save its address: ${error.message ?: "storage error"}"
                        } else {
                            error.message ?: "Aura could not start the local Ollama helper on the PC."
                        },
                    )
                }
            }
        }
    }

    fun saveGitHubRepository() {
        val repo = _conn.value.githubRepositoryDraft.trim().trim('/')
        if (repo.isNotBlank() && !repo.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+"))) {
            _conn.update { it.copy(githubMessage = "Use the GitHub format owner/repository, for example acme/business-app.") }
            return
        }
        viewModelScope.launch {
            settings.setGitHubBusinessRepository(repo)
            _conn.update { it.copy(githubMessage = if (repo.isBlank()) "Saved business repository cleared." else "Saved $repo as the business repository.") }
        }
    }

    fun connectGitHub() {
        val token = _conn.value.githubTokenDraft.trim().ifBlank { settings.githubToken().orEmpty() }
        if (token.isBlank()) {
            _conn.update { it.copy(githubMessage = "Paste a GitHub fine-grained token first.") }
            return
        }
        viewModelScope.launch {
            _conn.update { it.copy(connectingGitHub = true, githubMessage = null) }
            github.verifyToken(token).fold(
                onSuccess = { login ->
                    settings.saveGitHubToken(token)
                    _conn.update { it.copy(connectingGitHub = false, githubTokenDraft = "", githubConnectedAs = login, githubTokenConfigured = true, githubMessage = "Connected as @$login. Token saved encrypted on this phone.") }
                },
                onFailure = { error ->
                    _conn.update { it.copy(connectingGitHub = false, githubMessage = error.message ?: "Could not connect to GitHub.") }
                },
            )
        }
    }

    fun disconnectGitHub() {
        settings.clearGitHubToken()
        _conn.update { it.copy(githubConnectedAs = null, githubTokenConfigured = false, githubTokenDraft = "", githubMessage = "GitHub token removed from this phone.") }
    }

    fun beginGmailConnection() = _conn.update { it.copy(connectingGmail = true, gmailMessage = null) }

    fun saveGmailAuthorization(accessToken: String, grantedScopes: List<String>) {
        if (accessToken.isBlank()) {
            gmailAuthorizationFailed("Google did not return a Gmail access token. Try connecting again.")
            return
        }
        if (SettingsRepository.GMAIL_READONLY_SCOPE !in grantedScopes) {
            gmailAuthorizationFailed("Gmail read access was not granted. Aura cannot read your inbox without that permission.")
            return
        }
        settings.saveGmailAccessToken(accessToken)
        _conn.update {
            it.copy(
                connectingGmail = false,
                gmailAccessConfigured = true,
                gmailMessage = "Gmail is connected for read-only inbox access. Google access tokens expire; reconnect here when Aura asks.",
            )
        }
    }

    fun gmailAuthorizationFailed(message: String) {
        _conn.update { it.copy(connectingGmail = false, gmailMessage = message) }
    }

    fun disconnectGmail(revoked: Boolean) {
        settings.clearGmailAccessToken()
        _conn.update {
            it.copy(
                connectingGmail = false,
                gmailAccessConfigured = false,
                gmailMessage = if (revoked) "Gmail authorization was revoked and its token removed from this phone." else "Gmail token removed from this phone. If Google authorization remains, revoke it from your Google Account settings.",
            )
        }
    }

    fun beginGmailSendConnection() = _conn.update { it.copy(connectingGmailSend = true, gmailSendMessage = null) }

    fun saveGmailSendAuthorization(accessToken: String, grantedScopes: List<String>) {
        if (accessToken.isBlank()) {
            gmailSendAuthorizationFailed("Google did not return a Gmail send token. Try enabling Gmail sending again.")
            return
        }
        if (SettingsRepository.GMAIL_SEND_SCOPE !in grantedScopes) {
            gmailSendAuthorizationFailed("Gmail send permission was not granted. Aura will continue to prepare emails in your mail app.")
            return
        }
        settings.saveGmailSendAccessToken(accessToken)
        _conn.update {
            it.copy(
                connectingGmailSend = false,
                gmailSendAccessConfigured = true,
                gmailSendMessage = "Gmail sending is enabled. Aura can send only when you explicitly ask it to; the message content is sent to Gmail.",
            )
        }
    }

    fun gmailSendAuthorizationFailed(message: String) {
        _conn.update { it.copy(connectingGmailSend = false, gmailSendMessage = message) }
    }

    fun disconnectGmailSend(revoked: Boolean) {
        settings.clearGmailSendAccessToken()
        _conn.update {
            it.copy(
                connectingGmailSend = false,
                gmailSendAccessConfigured = false,
                gmailSendMessage = if (revoked) "Gmail sending permission was revoked and its token removed from this phone." else "Gmail send token removed from this phone.",
            )
        }
    }

    fun saveAndUseCloud() {
        val state = _conn.value
        val url = state.cloudUrlDraft.trim().trimEnd('/')
        val model = state.cloudModelDraft.trim()
        if (!url.startsWith("https://", ignoreCase = true)) {
            _conn.update { it.copy(cloudMessage = "Enter a secure HTTPS provider base URL.") }
            return
        }
        if (model.isBlank()) {
            _conn.update { it.copy(cloudMessage = "Enter the model name from your provider.") }
            return
        }
        if (state.cloudKeyDraft.isBlank() && !settings.hasCloudApiKey()) {
            _conn.update { it.copy(cloudMessage = "Enter an API key for your provider.") }
            return
        }
        viewModelScope.launch {
            _conn.update { it.copy(savingCloud = true, cloudMessage = null) }
            runCatching { settings.setCloudConfig(url, model, state.cloudKeyDraft) }
                .onSuccess {
                    _conn.update {
                        it.copy(
                            savingCloud = false,
                            cloudKeyDraft = "",
                            cloudKeyConfigured = settings.hasCloudApiKey(),
                            cloudMessage = "Cloud provider saved and selected. Chat requests will go to this service and may incur charges.",
                        )
                    }
                }
                .onFailure { error ->
                    _conn.update {
                        it.copy(savingCloud = false, cloudMessage = "Could not save provider: ${error.message ?: "storage error"}")
                    }
                }
        }
    }

    fun discoverCloudModels() {
        val requestGeneration = ++cloudModelDiscoveryGeneration
        cloudModelDiscoveryJob?.cancel()
        val state = _conn.value
        val baseUrl = state.cloudUrlDraft.trim().trimEnd('/')
        val apiKey = state.cloudKeyDraft.trim().ifBlank { settings.cloudApiKey().orEmpty() }
        if (apiKey.isBlank()) {
            _conn.update { it.copy(cloudModelsMessage = "Enter or save an API key before browsing models.") }
            return
        }

        cloudModelDiscoveryJob = viewModelScope.launch {
            _conn.update {
                it.copy(
                    loadingCloudModels = true,
                    cloudModels = emptyList(),
                    cloudModelsMessage = "Loading models from the configured provider…",
                )
            }
            try {
                val models = cloud.listModels(baseUrl = baseUrl, apiKey = apiKey)
                if (requestGeneration != cloudModelDiscoveryGeneration) return@launch
                _conn.update {
                    it.copy(
                        loadingCloudModels = false,
                        cloudModels = models,
                        cloudModelsMessage = if (models.isEmpty()) {
                            "No models were returned. Enter a model ID manually or check the provider URL."
                        } else {
                            "${models.size} models loaded. Choose one to fill the model ID."
                        },
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (requestGeneration != cloudModelDiscoveryGeneration) return@launch
                _conn.update {
                    it.copy(
                        loadingCloudModels = false,
                        cloudModels = emptyList(),
                        cloudModelsMessage = error.message ?: "Could not load models from this provider.",
                    )
                }
            }
        }
    }

    fun testSavedCloudConnection() {
        viewModelScope.launch {
            val config = settings.settings.first()
            if (!settings.hasCloudApiKey()) {
                _conn.update { it.copy(cloudMessage = "Save an API key before testing the cloud connection.") }
                return@launch
            }
            if (config.cloudModel.isBlank()) {
                _conn.update { it.copy(cloudMessage = "Save a model ID before testing the cloud connection.") }
                return@launch
            }

            _conn.update { it.copy(testingCloud = true, cloudMessage = "Testing the saved provider and model…") }
            try {
                val chunks = cloud.testConnection(
                    model = config.cloudModel,
                    timeoutSeconds = config.requestTimeoutSeconds.coerceAtMost(45),
                ).toList()
                val error = chunks.filterIsInstance<ChatChunk.Error>().firstOrNull()
                val responseText = chunks.filterIsInstance<ChatChunk.Delta>().joinToString("") { it.text }
                val resultMessage = when {
                    error != null -> "Cloud connection test failed: ${error.error.message}"
                    responseText.isNotBlank() -> "Cloud connection works. The saved model returned a response."
                    else -> "Cloud connection test failed: the provider returned no text."
                }
                _conn.update { it.copy(testingCloud = false, cloudMessage = resultMessage) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _conn.update {
                    it.copy(
                        testingCloud = false,
                        cloudMessage = "Cloud connection test failed: ${error.message ?: "unexpected provider error"}",
                    )
                }
            }
        }
    }

    fun useOllama() = viewModelScope.launch {
        localProviderSelectionInitiated = true
        cancelOllamaSettingsRequests()
        settings.useOllama()
        saveUrlAndTest()
    }

    fun testSelectedLocalModelReply() {
        if (_conn.value.testingLocalModelReply) return
        _conn.update {
            it.copy(
                testingLocalModelReply = true,
                localModelReplyTestMessage = "Checking the selected local model…",
                localModelReplyTestIsError = false,
            )
        }
        viewModelScope.launch {
            try {
                val config = settings.settings.first()
                val model = config.selectedModel?.trim().orEmpty()
                val current = _conn.value
                if (model.isBlank()) {
                    _conn.update {
                        it.copy(
                            localModelReplyTestMessage = "Select a local model before testing a reply.",
                            localModelReplyTestIsError = true,
                        )
                    }
                    return@launch
                }
                if (current.connected != true || current.models.none { it.name == model }) {
                    _conn.update {
                        it.copy(
                            localModelReplyTestMessage = "Connect to Ollama and refresh its model list before testing $model.",
                            localModelReplyTestIsError = true,
                        )
                    }
                    return@launch
                }

                _conn.update {
                    it.copy(localModelReplyTestMessage = "Sending a short local reply test to $model…")
                }
                val chunks = ollama.chatOneShot(
                    model = model,
                    messages = listOf(OllamaChatMessage(role = "user", content = "Reply with exactly AURA_LOCAL_OK.")),
                    temperature = 0.0,
                    timeoutSeconds = config.requestTimeoutSeconds.coerceIn(30, 60),
                    numCtx = 1024,
                    numPredict = 24,
                    hostedCloud = false,
                ).toList()
                val error = chunks.filterIsInstance<ChatChunk.Error>().firstOrNull()
                val response = chunks.filterIsInstance<ChatChunk.Delta>().joinToString("") { it.text }
                    .replace(Regex("\\s+"), " ")
                    .trim()
                val resultMessage = when {
                    error != null -> "Local model test failed: ${error.error.message}"
                    response.isNotBlank() -> "Local model replied: ${response.take(100)}. Ollama was asked to unload it after this test."
                    else -> "Local model test failed: Ollama returned no text."
                }
                _conn.update {
                    it.copy(
                        testingLocalModelReply = false,
                        localModelReplyTestMessage = resultMessage,
                        localModelReplyTestIsError = error != null || response.isBlank(),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _conn.update {
                    it.copy(
                        testingLocalModelReply = false,
                        localModelReplyTestMessage = "Local model test failed: ${error.message ?: "unexpected Ollama error"}",
                        localModelReplyTestIsError = true,
                    )
                }
            } finally {
                _conn.update { it.copy(testingLocalModelReply = false) }
            }
        }
    }

    fun saveAndUseOllamaCloud() {
        val state = _conn.value
        val model = state.ollamaCloudModelDraft.trim()
        if (model.isBlank()) {
            _conn.update { it.copy(ollamaCloudMessage = "Enter an Ollama Cloud model name.") }
            return
        }
        if (state.ollamaCloudKeyDraft.isBlank() && !settings.hasOllamaCloudApiKey()) {
            _conn.update { it.copy(ollamaCloudMessage = "Enter an Ollama API key. It will be stored encrypted on this phone.") }
            return
        }
        viewModelScope.launch {
            _conn.update { it.copy(savingOllamaCloud = true, ollamaCloudMessage = null) }
            runCatching { settings.setOllamaCloudConfig(model, state.ollamaCloudKeyDraft) }
                .onSuccess {
                    _conn.update {
                        it.copy(
                            savingOllamaCloud = false,
                            ollamaCloudKeyDraft = "",
                            ollamaCloudKeyConfigured = settings.hasOllamaCloudApiKey(),
                            ollamaCloudMessage = "Ollama Gemma 4 Cloud selected. Send a message to verify the connection; cloud usage may be billed.",
                        )
                    }
                }
                .onFailure { error ->
                    _conn.update { it.copy(savingOllamaCloud = false, ollamaCloudMessage = "Could not save Ollama Cloud: ${error.message ?: "storage error"}") }
                }
        }
    }

    fun saveUrlAndTest() {
        cancelOllamaSettingsRequests()
        val validation = OllamaEndpointPolicy.validate(
            _conn.value.urlDraft,
            isAndroidEmulator = isAndroidEmulator(),
            allowLoopbackForAdbTunnel = _conn.value.adbTunnelEnabled,
        )
        if (validation is OllamaEndpointValidation.Invalid) {
            val recovery = OllamaPhysicalDeviceAddressRecoveryPolicy.recover(
                rawCurrentUrl = _conn.value.urlDraft,
                lastLanBaseUrl = lastLanOllamaUrl,
                isAndroidEmulator = isAndroidEmulator(),
                adbTunnelEnabled = _conn.value.adbTunnelEnabled,
            )
            if (recovery != null) {
                lastLanOllamaUrl = recovery.rememberedLanUrl
                _conn.update {
                    it.copy(
                        urlDraft = recovery.baseUrl,
                        adbTunnelEnabled = recovery.useAdbTunnel,
                        connected = null,
                        serverVersion = null,
                        models = emptyList(),
                        message = null,
                    )
                }
                saveUrlAndTest()
                return
            }
            _conn.update {
                it.copy(testing = false, connected = false, message = validation.message)
            }
            return
        }
        val url = (validation as OllamaEndpointValidation.Valid).baseUrl
        val request = ollamaSettingsRequestTracker.begin()
        val usesAdbTunnel = _conn.value.adbTunnelEnabled
        val lastLanUrl = lastLanOllamaUrl
        _conn.update {
            it.copy(
                urlDraft = url,
                testing = true,
                connected = null,
                serverVersion = null,
                models = emptyList(),
                message = null,
                modelPullStatus = null,
                modelPullTotalBytes = 0L,
                modelPullCompletedBytes = 0L,
                modelPullMessage = null,
            )
        }
        ollamaConnectionTestJob = viewModelScope.launch {
            try {
                if (usesAdbTunnel) settings.rememberOllamaLanBaseUrl(lastLanUrl)
                settings.setBaseUrl(url)
                if (!ollamaSettingsRequestTracker.isCurrent(request)) return@launch
                when (val result = ollama.testConnection(url)) {
                    is OllamaResult.Success -> {
                        if (!ollamaSettingsRequestTracker.isCurrent(request)) return@launch
                        _conn.update {
                            it.copy(testing = false, connected = true, serverVersion = result.value, message = "Connected to Ollama ${result.value}")
                        }
                        ollamaConnectionTestJob = null
                        startModelDiscovery(url, request)
                    }
                    is OllamaResult.Failure -> {
                        if (!ollamaSettingsRequestTracker.isCurrent(request)) return@launch
                        if (tryLanFallback(url, request, currentRouteFailed = true)) {
                            ollamaConnectionTestJob = null
                            return@launch
                        }
                        if (tryLocalPortFallback(url, request, currentRouteFailed = true)) {
                            ollamaConnectionTestJob = null
                            return@launch
                        }
                        if (tryAdbTunnelFallback(url, request, currentRouteFailed = true)) {
                            ollamaConnectionTestJob = null
                            return@launch
                        }
                        if (!ollamaSettingsRequestTracker.isCurrent(request)) return@launch
                        _conn.update {
                            it.copy(
                                testing = false,
                                connected = false,
                                message = if (usesAdbTunnel) {
                                    "${result.error.message} Keep connect_phone_ollama.ps1 running on the PC and reconnect ADB if the phone or PC restarted."
                                } else result.error.message,
                            )
                        }
                        ollamaConnectionTestJob = null
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (!ollamaSettingsRequestTracker.isCurrent(request)) return@launch
                _conn.update {
                    it.copy(
                        testing = false,
                        connected = false,
                        message = if (usesAdbTunnel) {
                            "${error.message ?: "Could not connect to Ollama."} Keep connect_phone_ollama.ps1 running on the PC and reconnect ADB if the phone or PC restarted."
                        } else error.message ?: "Could not connect to Ollama.",
                    )
                }
                ollamaConnectionTestJob = null
            }
        }
    }

    private fun isAndroidEmulator(): Boolean =
        Build.FINGERPRINT.orEmpty().startsWith("generic", ignoreCase = true) ||
            Build.MODEL.orEmpty().contains("Emulator", ignoreCase = true) ||
            Build.HARDWARE.orEmpty().equals("goldfish", ignoreCase = true) ||
            Build.HARDWARE.orEmpty().equals("ranchu", ignoreCase = true)

    /**
     * Recover a stale ADB reverse setup when the PC Wi-Fi route is reachable.
     * A failed current route is enough to persist the LAN route even when no
     * models are installed; an active empty tunnel is kept unless LAN has a model.
     */
    private suspend fun tryLanFallback(
        currentUrl: String,
        request: Long,
        currentRouteFailed: Boolean,
    ): Boolean {
        if (!ollamaSettingsRequestTracker.isCurrent(request) || _conn.value.urlDraft != currentUrl) return false
        val fallbackRaw = OllamaLanFallbackPolicy.fallbackUrl(
            currentUrl = currentUrl,
            lastLanUrl = settings.settings.first().ollamaLastLanBaseUrl,
            adbTunnelEnabled = _conn.value.adbTunnelEnabled,
        ) ?: return false
        val fallbackUrl = when (val validation = OllamaEndpointPolicy.validate(
            fallbackRaw,
            isAndroidEmulator = isAndroidEmulator(),
        )) {
            is OllamaEndpointValidation.Valid -> validation.baseUrl
            is OllamaEndpointValidation.Invalid -> return false
        }
        if (!ollamaSettingsRequestTracker.isCurrent(request)) return false
        val models = when (val result = ollama.listModels(fallbackUrl)) {
            is OllamaResult.Success -> result.value
            is OllamaResult.Failure -> return false
        }
        if (
            !OllamaLanFallbackPolicy.shouldPersistFallback(currentRouteFailed, models.size) ||
            !ollamaSettingsRequestTracker.isCurrent(request)
        ) return false
        val savedModel = settings.settings.first().selectedModel
        if (!ollamaSettingsRequestTracker.isCurrent(request)) return false
        val selectedModel = OllamaModelSelectionPolicy.resolve(models, savedModel)
        settings.setBaseUrl(fallbackUrl)
        if (selectedModel != null && selectedModel != savedModel) settings.setModel(selectedModel)
        if (!ollamaSettingsRequestTracker.isCurrent(request)) return false
        lastLanOllamaUrl = fallbackUrl
        _conn.update {
            it.copy(
                urlDraft = fallbackUrl,
                adbTunnelEnabled = false,
                testing = false,
                discovering = false,
                connected = true,
                // /api/tags already confirms the fallback server is reachable.
                // Avoid a second sequential HTTP probe on this recovery path.
                serverVersion = null,
                models = models,
                message = if (models.isEmpty()) {
                    OllamaEmptyModelListMessagePolicy.message(usedLanFallback = true)
                } else {
                    "The ADB tunnel wasn't available. Aura connected directly to your PC over Wi-Fi."
                },
            )
        }
        ollamaConnectionTestJob = null
        ollamaModelDiscoveryJob = null
        return true
    }

    /**
     * A PC may expose Ollama on either the standard port or Aura's on-demand
     * port. Use a reachable alternate after the requested route fails, even
     * when the server's model list is empty; this never starts Ollama on the PC.
     */
    private suspend fun tryLocalPortFallback(
        currentUrl: String,
        request: Long,
        currentRouteFailed: Boolean,
    ): Boolean {
        if (!ollamaSettingsRequestTracker.isCurrent(request) || _conn.value.urlDraft != currentUrl) return false
        val fallbackRaw = OllamaLocalPortFallbackPolicy.fallbackUrl(currentUrl) ?: return false
        val fallbackUrl = when (val validation = OllamaEndpointPolicy.validate(
            fallbackRaw,
            isAndroidEmulator = isAndroidEmulator(),
        )) {
            is OllamaEndpointValidation.Valid -> validation.baseUrl
            is OllamaEndpointValidation.Invalid -> return false
        }
        val models = when (val result = ollama.listModels(fallbackUrl)) {
            is OllamaResult.Success -> result.value
            is OllamaResult.Failure -> return false
        }
        if (
            !OllamaLocalPortFallbackPolicy.shouldPersistFallback(currentRouteFailed, models.size) ||
            !ollamaSettingsRequestTracker.isCurrent(request)
        ) return false

        val savedModel = settings.settings.first().selectedModel
        val selectedModel = OllamaModelSelectionPolicy.resolve(models, savedModel)
        settings.setBaseUrl(fallbackUrl)
        if (selectedModel != null && selectedModel != savedModel) settings.setModel(selectedModel)
        if (!ollamaSettingsRequestTracker.isCurrent(request)) return false
        lastLanOllamaUrl = fallbackUrl
        _conn.update {
            it.copy(
                urlDraft = fallbackUrl,
                adbTunnelEnabled = false,
                testing = false,
                discovering = false,
                connected = true,
                // /api/tags already confirms the fallback server is reachable.
                serverVersion = null,
                models = models,
                message = if (models.isEmpty()) {
                    OllamaEmptyModelListMessagePolicy.message(usedAlternateLocalPort = true)
                } else {
                    "Aura found the Ollama server on its alternate local port and connected to its downloaded models."
                },
            )
        }
        ollamaConnectionTestJob = null
        ollamaModelDiscoveryJob = null
        return true
    }

    /** Automatically use the paired PC tunnel when private Wi-Fi cannot reach this PC. */
    private suspend fun tryAdbTunnelFallback(
        currentUrl: String,
        request: Long,
        currentRouteFailed: Boolean,
    ): Boolean {
        if (!ollamaSettingsRequestTracker.isCurrent(request) || _conn.value.urlDraft != currentUrl) return false
        val fallbackRaw = OllamaAdbTunnelFallbackPolicy.fallbackUrl(
            currentUrl = currentUrl,
            adbTunnelEnabled = _conn.value.adbTunnelEnabled,
        ) ?: return false
        val fallbackUrl = when (val validation = OllamaEndpointPolicy.validate(
            fallbackRaw,
            isAndroidEmulator = isAndroidEmulator(),
            allowLoopbackForAdbTunnel = true,
        )) {
            is OllamaEndpointValidation.Valid -> validation.baseUrl
            is OllamaEndpointValidation.Invalid -> return false
        }
        val models = when (val result = ollama.listModels(fallbackUrl)) {
            is OllamaResult.Success -> result.value
            is OllamaResult.Failure -> return false
        }
        if (!OllamaAdbTunnelFallbackPolicy.shouldPersistFallback(currentRouteFailed, models.size) ||
            !ollamaSettingsRequestTracker.isCurrent(request)
        ) return false

        val savedModel = settings.settings.first().selectedModel
        if (!ollamaSettingsRequestTracker.isCurrent(request)) return false
        val selectedModel = OllamaModelSelectionPolicy.resolve(models, savedModel)
        settings.rememberOllamaLanBaseUrl(currentUrl)
        settings.setBaseUrl(fallbackUrl)
        if (selectedModel != null && selectedModel != savedModel) settings.setModel(selectedModel)
        if (!ollamaSettingsRequestTracker.isCurrent(request)) return false
        lastLanOllamaUrl = currentUrl
        _conn.update {
            it.copy(
                urlDraft = fallbackUrl,
                adbTunnelEnabled = true,
                testing = false,
                discovering = false,
                connected = true,
                // /api/tags already confirms the fallback server is reachable.
                serverVersion = null,
                models = models,
                message = if (models.isEmpty()) {
                    "Aura reached Ollama through the PC tunnel, but Ollama reports no installed models."
                } else {
                    "The PC Wi-Fi route was unavailable. Aura switched to the ADB tunnel and loaded the local models."
                },
            )
        }
        ollamaConnectionTestJob = null
        ollamaModelDiscoveryJob = null
        return true
    }

    private companion object {
        const val ADB_TUNNEL_OLLAMA_URL = OllamaAdbTunnelFallbackPolicy.TUNNEL_URL
    }

    fun discoverModels() {
        cancelOllamaSettingsRequests()
        val request = ollamaSettingsRequestTracker.begin()
        startModelDiscovery(_conn.value.urlDraft, request)
    }

    fun onModelPullDraftChange(value: String) = _conn.update {
        it.copy(modelPullDraft = value, modelPullMessage = null, modelPullMessageIsError = false)
    }

    fun pullModelToPc() {
        val current = _conn.value
        val modelName = OllamaModelPullNamePolicy.normalize(current.modelPullDraft)
        if (modelName == null) {
            _conn.update {
                it.copy(
                    modelPullMessage = "Enter a model name such as qwen3:1.7b.",
                    modelPullMessageIsError = true,
                )
            }
            return
        }
        if (current.connected != true) {
            _conn.update {
                it.copy(
                    modelPullMessage = "Connect to the PC's Ollama server before downloading a model.",
                    modelPullMessageIsError = true,
                )
            }
            return
        }
        if (ollamaModelPullJob?.isActive == true) return

        val request = ++ollamaModelPullGeneration
        val host = current.urlDraft
        _conn.update {
            it.copy(
                pullingModel = modelName,
                modelPullStatus = "Starting download on the PC…",
                modelPullTotalBytes = 0L,
                modelPullCompletedBytes = 0L,
                modelPullMessage = null,
                modelPullMessageIsError = false,
            )
        }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                ollama.pullModel(modelName, host).collect { progress ->
                    if (request != ollamaModelPullGeneration) return@collect
                    updateModelPullProgress(progress)
                }
                if (request != ollamaModelPullGeneration) return@launch
                when (val result = ollama.listModels(host)) {
                    is OllamaResult.Success -> {
                        val savedModel = settings.settings.first().selectedModel
                        val selectedModel = OllamaModelSelectionPolicy.resolve(result.value, savedModel)
                        if (selectedModel != null && selectedModel != savedModel) settings.setModel(selectedModel)
                        _conn.update {
                            it.copy(
                                pullingModel = null,
                                modelPullStatus = null,
                                modelPullTotalBytes = 0L,
                                modelPullCompletedBytes = 0L,
                                connected = true,
                                models = result.value,
                                modelPullMessage = "$modelName is installed on the PC. Select it below to use it.",
                                modelPullMessageIsError = false,
                            )
                        }
                    }
                    is OllamaResult.Failure -> {
                        _conn.update {
                            it.copy(
                                pullingModel = null,
                                modelPullStatus = null,
                                modelPullTotalBytes = 0L,
                                modelPullCompletedBytes = 0L,
                                modelPullMessage = "$modelName downloaded, but Aura couldn't refresh the model list. Tap Refresh.",
                                modelPullMessageIsError = true,
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (request == ollamaModelPullGeneration) {
                    _conn.update {
                        it.copy(
                            pullingModel = null,
                            modelPullStatus = null,
                            modelPullTotalBytes = 0L,
                            modelPullCompletedBytes = 0L,
                            modelPullMessage = error.message ?: "Aura couldn't download that model from Ollama.",
                            modelPullMessageIsError = true,
                        )
                    }
                }
            } finally {
                if (request == ollamaModelPullGeneration) ollamaModelPullJob = null
            }
        }
        ollamaModelPullJob = job
        job.start()
    }

    fun cancelModelPull() {
        if (_conn.value.pullingModel == null) return
        cancelOllamaModelPull("Download stopped. Start it again later to resume.")
    }

    private fun cancelOllamaModelPull(message: String?) {
        if (_conn.value.pullingModel == null) return
        ollamaModelPullGeneration++
        ollamaModelPullJob?.cancel()
        ollamaModelPullJob = null
        _conn.update {
            it.copy(
                pullingModel = null,
                modelPullStatus = null,
                modelPullTotalBytes = 0L,
                modelPullCompletedBytes = 0L,
                modelPullMessage = message,
                modelPullMessageIsError = false,
            )
        }
    }

    private fun updateModelPullProgress(progress: OllamaPullProgress) {
        _conn.update {
            it.copy(
                modelPullStatus = progress.status ?: "Downloading on the PC…",
                modelPullTotalBytes = progress.total ?: it.modelPullTotalBytes,
                modelPullCompletedBytes = progress.completed ?: it.modelPullCompletedBytes,
            )
        }
    }

    private fun startModelDiscovery(baseUrl: String, request: Long) {
        if (!ollamaSettingsRequestTracker.isCurrent(request)) return
        ollamaModelDiscoveryJob = viewModelScope.launch {
            if (!ollamaSettingsRequestTracker.isCurrent(request) || _conn.value.urlDraft != baseUrl) return@launch
            _conn.update { it.copy(discovering = true, message = null) }
            try {
                val result = ollama.listModels(baseUrl)
                val needsLanFallback = when (result) {
                    is OllamaResult.Success -> result.value.isEmpty()
                    is OllamaResult.Failure -> true
                }
                if (
                    needsLanFallback && tryLanFallback(
                        baseUrl,
                        request,
                        currentRouteFailed = result is OllamaResult.Failure,
                    )
                ) return@launch
                if (needsLanFallback && tryLocalPortFallback(
                        baseUrl,
                        request,
                        currentRouteFailed = result is OllamaResult.Failure,
                    )
                ) return@launch
                if (needsLanFallback && tryAdbTunnelFallback(
                        baseUrl,
                        request,
                        currentRouteFailed = result is OllamaResult.Failure,
                    )
                ) return@launch
                when (result) {
                    is OllamaResult.Success -> {
                        if (!ollamaSettingsRequestTracker.isCurrent(request) || _conn.value.urlDraft != baseUrl) return@launch
                        val savedModel = settings.settings.first().selectedModel
                        if (!ollamaSettingsRequestTracker.isCurrent(request) || _conn.value.urlDraft != baseUrl) return@launch
                        val selectedModel = OllamaModelSelectionPolicy.resolve(result.value, savedModel)
                        if (selectedModel != null && selectedModel != savedModel) {
                            settings.setModel(selectedModel)
                        }
                        if (!ollamaSettingsRequestTracker.isCurrent(request) || _conn.value.urlDraft != baseUrl) return@launch
                        _conn.update {
                            it.copy(
                                discovering = false,
                                connected = true,
                                models = result.value,
                                message = if (result.value.isEmpty()) {
                                    OllamaEmptyModelListMessagePolicy.message()
                                } else null,
                            )
                        }
                        ollamaModelDiscoveryJob = null
                    }
                    is OllamaResult.Failure -> {
                        if (!ollamaSettingsRequestTracker.isCurrent(request) || _conn.value.urlDraft != baseUrl) return@launch
                        _conn.update { it.copy(discovering = false, connected = false, models = emptyList(), message = result.error.message) }
                        ollamaModelDiscoveryJob = null
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (!ollamaSettingsRequestTracker.isCurrent(request) || _conn.value.urlDraft != baseUrl) return@launch
                _conn.update {
                    it.copy(
                        discovering = false,
                        connected = false,
                        models = emptyList(),
                        message = error.message ?: "Could not load models from Ollama.",
                    )
                }
                ollamaModelDiscoveryJob = null
            }
        }
    }

    private fun cancelOllamaSettingsRequests() {
        ollamaSettingsRequestTracker.invalidate()
        ollamaConnectionTestJob?.cancel()
        ollamaConnectionTestJob = null
        ollamaModelDiscoveryJob?.cancel()
        ollamaModelDiscoveryJob = null
        _conn.update { it.copy(testing = false, discovering = false) }
    }

    fun selectLocalModel(name: String) = viewModelScope.launch {
        localProviderSelectionInitiated = true
        settings.selectLocalModel(name, _conn.value.urlDraft)
    }
    fun setTimeout(seconds: Int) = viewModelScope.launch { settings.setTimeout(seconds) }
    fun setTemperature(value: Int) = viewModelScope.launch { settings.setTemperature(value) }
    fun setAutonomy(enabled: Boolean) = viewModelScope.launch { settings.setAutonomy(enabled) }
    fun setAutomaticProviderFallback(enabled: Boolean) =
        viewModelScope.launch { settings.setAutomaticProviderFallback(enabled) }
    fun setDirectResponseMode(enabled: Boolean) = viewModelScope.launch { settings.setDirectResponseMode(enabled) }
    fun setWakeWord(enabled: Boolean) = viewModelScope.launch {
        if (!enabled) {
            settings.setWakeWord(false)
            WakeWordService.stop(context)
            _wakeWordMessage.value = null
            return@launch
        }

        settings.setWakeWord(true)
        runCatching { WakeWordService.start(context) }
            .onSuccess {
                _wakeWordMessage.value = "Wake listener requested. Wait for the quiet Aura hands-free notification to say it is ready before speaking."
            }
            .onFailure { error ->
                settings.setWakeWord(false)
                _wakeWordMessage.value = "Could not start the wake listener: ${error.message ?: "check permissions"}"
            }
    }

    fun reportWakeWordPermissionDenied() {
        _wakeWordMessage.value = "Allow microphone access to enable the wake listener."
    }

    fun onElevenLabsApiKeyChange(value: String) = _elevenLabsUi.update {
        it.copy(apiKeyDraft = value, message = null)
    }

    fun loadElevenLabsVoices() = viewModelScope.launch {
        val draft = _elevenLabsUi.value.apiKeyDraft.trim()
        val key = draft.ifBlank { settings.elevenLabsApiKey().orEmpty() }
        if (key.isBlank()) {
            _elevenLabsUi.update { it.copy(message = "Paste your ElevenLabs API key here first.") }
            return@launch
        }

        _elevenLabsUi.update { it.copy(busy = true, message = "Checking the key and loading your voices…") }
        try {
            val voices = elevenLabsSpeech.loadSavedVoices(key)
            if (draft.isNotBlank()) settings.saveElevenLabsApiKey(key)
            val storedSettings = settings.settings.first()
            val storedVoiceId = storedSettings.speechVoiceId
            val selectedVoiceId = ElevenLabsVoiceSelectionPolicy.resolve(
                voices = voices,
                selectedVoiceId = storedVoiceId,
                preferredAustrianStyle = AustrianVoiceDesignStyle.fromId(storedSettings.austrianVoiceDesignStyleId),
            )
            val selectedVoice = selectedVoiceId?.let { id ->
                voices.firstOrNull { "elevenlabs:${it.id}" == id }
            }
            if (selectedVoiceId != null && selectedVoiceId != storedVoiceId) {
                settings.setSpeechVoice(selectedVoiceId)
                speaker.selectVoice(selectedVoiceId)
            }
            _elevenLabsVoiceOptions.value = voices.map(::toSpeechVoiceOption)
            _elevenLabsUi.update {
                it.copy(
                    apiKeyDraft = "",
                    keyConfigured = true,
                    message = if (voices.isEmpty()) {
                        "No voices came back. Check that the voice is saved and accessible to this key. If this is a service-account key, share the voice with that service account, then load again."
                    } else if (selectedVoiceId != null) {
                        "Loaded ${voices.size} ElevenLabs voices. ${selectedVoice?.name ?: "Your saved voice"} is selected and ready."
                    } else {
                        "Loaded ${voices.size} ElevenLabs voices. Your chosen phone voice remains active; tap Choose voice to switch."
                    },
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _elevenLabsUi.update {
                it.copy(message = error.message ?: "Aura could not load your ElevenLabs voices.")
            }
        } finally {
            _elevenLabsUi.update { it.copy(busy = false) }
        }
    }

    fun removeElevenLabsKey() = viewModelScope.launch {
        settings.clearElevenLabsApiKey()
        _elevenLabsVoiceOptions.value = emptyList()
        val selectedVoice = settings.settings.first().speechVoiceId
        if (selectedVoice.startsWith("elevenlabs:")) {
            settings.setSpeechVoice("")
            speaker.selectVoice("")
        }
        _elevenLabsUi.update {
            it.copy(apiKeyDraft = "", keyConfigured = false, message = "ElevenLabs key removed from this phone.", designPreviews = emptyList())
        }
    }

    fun designAustrianDeepMaleVoice(style: AustrianVoiceDesignStyle) = viewModelScope.launch {
        val draft = _elevenLabsUi.value.apiKeyDraft.trim()
        val key = draft.ifBlank { settings.elevenLabsApiKey().orEmpty() }
        if (key.isBlank()) {
            _elevenLabsUi.update { it.copy(message = "Add your ElevenLabs API key in Settings before creating this voice.") }
            return@launch
        }
        _elevenLabsUi.update {
            it.copy(busy = true, message = "Creating three ${style.label.lowercase()} Austrian male samples. This uses ElevenLabs credits…", designPreviews = emptyList())
        }
        try {
            if (draft.isNotBlank()) settings.saveElevenLabsApiKey(key)
            val previews = elevenLabsSpeech.designVoice(
                apiKey = key,
                voiceDescription = style.description,
                previewText = AustrianVoiceDesignStyle.PREVIEW_TEXT,
                styleId = style.id,
            )
            _elevenLabsUi.update {
                it.copy(
                    apiKeyDraft = "",
                    keyConfigured = true,
                    designPreviews = previews,
                    message = "Choose a ${style.label.lowercase()} sample to listen to. Save the one you like; it will appear under Male voices.",
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _elevenLabsUi.update { it.copy(message = error.message ?: "Aura could not create the Austrian voice samples.") }
        } finally {
            _elevenLabsUi.update { it.copy(busy = false) }
        }
    }

    fun previewDesignedVoice(preview: ElevenLabsVoiceDesignPreview) {
        if (_previewingVoiceId.value != null) return
        val previewId = "voice-design:${preview.generatedVoiceId}"
        _previewingVoiceId.value = previewId
        viewModelScope.launch {
            try {
                val audio = Base64.decode(preview.audioBase64, Base64.DEFAULT)
                speaker.playAudioPreview(audio, AustrianVoiceDesignStyle.PREVIEW_TEXT)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _elevenLabsUi.update { it.copy(message = error.message ?: "Aura could not play this sample.") }
            } finally {
                _previewingVoiceId.value = null
            }
        }
    }

    fun saveDesignedVoice(preview: ElevenLabsVoiceDesignPreview) = viewModelScope.launch {
        val key = settings.elevenLabsApiKey().orEmpty()
        if (key.isBlank()) {
            _elevenLabsUi.update { it.copy(message = "Add your ElevenLabs API key again before saving this sample.") }
            return@launch
        }
        _elevenLabsUi.update { it.copy(busy = true, message = "Saving this voice to your ElevenLabs account…") }
        try {
            val voiceId = elevenLabsSpeech.saveDesignedVoice(
                apiKey = key,
                generatedVoiceId = preview.generatedVoiceId,
                voiceName = "${AustrianVoiceDesignStyle.fromId(preview.styleId).voiceName} ${preview.index}",
                voiceDescription = AustrianVoiceDesignStyle.fromId(preview.styleId).description,
            )
            val selectedId = "elevenlabs:$voiceId"
            val voices = runCatching { elevenLabsSpeech.loadSavedVoices(key) }.getOrNull()
            val loadedVoices = voices?.map(::toSpeechVoiceOption).orEmpty()
            val savedVoiceOption = loadedVoices.firstOrNull { it.id == selectedId }
                ?: SpeechVoiceGenderPolicy.austrianDeepMaleOption(
                    selectedId,
                    preview.index,
                    AustrianVoiceDesignStyle.fromId(preview.styleId).label,
                )
            _elevenLabsVoiceOptions.value = (loadedVoices.filterNot { it.id == selectedId } + savedVoiceOption)
            settings.setSpeechVoice(selectedId)
            speaker.selectVoice(selectedId)
            _elevenLabsUi.update {
                val remaining = it.designPreviews.filterNot { candidate -> candidate.generatedVoiceId == preview.generatedVoiceId }
                it.copy(
                    designPreviews = remaining,
                    message = if (remaining.isEmpty()) {
                        "Saved and selected ${AustrianVoiceDesignStyle.fromId(preview.styleId).voiceName} ${preview.index}. It is listed under Male voices."
                    } else {
                        "Saved and selected ${AustrianVoiceDesignStyle.fromId(preview.styleId).voiceName} ${preview.index}. Preview or save the other ${remaining.size} samples too."
                    },
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _elevenLabsUi.update { it.copy(message = error.message ?: "Aura could not save this voice.") }
        } finally {
            _elevenLabsUi.update { it.copy(busy = false) }
        }
    }

    /** Save the user's already-generated Option 3 without generating or billing for new previews. */
    fun saveSelectedAustrianPreview3() = viewModelScope.launch {
        val keyDraft = _elevenLabsUi.value.apiKeyDraft.trim()
        val key = keyDraft.ifBlank { settings.elevenLabsApiKey().orEmpty() }
        if (key.isBlank()) {
            _elevenLabsUi.update { it.copy(message = "Enter your ElevenLabs key above to save Option 3.") }
            return@launch
        }
        val style = AustrianVoiceDesignStyle.CINEMATIC
        _elevenLabsUi.update { it.copy(busy = true, message = "Saving your existing Austrian voice Option 3…") }
        try {
            if (keyDraft.isNotBlank()) settings.saveElevenLabsApiKey(key)
            val savedVoices = elevenLabsSpeech.loadSavedVoices(key)
            val existingVoice = savedVoices.firstOrNull { it.id == SELECTED_AUSTRIAN_PREVIEW_ID }
            if (existingVoice != null) {
                val selectedId = "elevenlabs:${existingVoice.id}"
                val loadedVoices = savedVoices.map(::toSpeechVoiceOption)
                val selectedVoice = loadedVoices.firstOrNull { it.id == selectedId }
                    ?: SpeechVoiceGenderPolicy.austrianDeepMaleOption(selectedId, 3, style.label)
                _elevenLabsVoiceOptions.value = loadedVoices.filterNot { it.id == selectedId } + selectedVoice
                settings.setSpeechVoice(selectedId)
                speaker.selectVoice(selectedId)
                _elevenLabsUi.update {
                    it.copy(
                        apiKeyDraft = "",
                        keyConfigured = true,
                        message = "Selected your existing Austrian male Option 3. No duplicate voice was saved.",
                    )
                }
                return@launch
            }
            val savedId = elevenLabsSpeech.saveDesignedVoice(
                apiKey = key,
                generatedVoiceId = SELECTED_AUSTRIAN_PREVIEW_ID,
                voiceName = "${style.voiceName} 3",
                voiceDescription = style.description,
            )
            val selectedId = "elevenlabs:$savedId"
            val loadedVoices = runCatching { elevenLabsSpeech.loadSavedVoices(key) }
                .getOrNull().orEmpty().map(::toSpeechVoiceOption)
            val savedVoice = loadedVoices.firstOrNull { it.id == selectedId }
                ?: SpeechVoiceGenderPolicy.austrianDeepMaleOption(selectedId, 3, style.label)
            _elevenLabsVoiceOptions.value = loadedVoices.filterNot { it.id == selectedId } + savedVoice
            settings.setSpeechVoice(selectedId)
            speaker.selectVoice(selectedId)
            _elevenLabsUi.update {
                it.copy(
                    apiKeyDraft = "",
                    keyConfigured = true,
                    message = "Saved and selected your existing Austrian male Option 3. No new previews were generated.",
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _elevenLabsUi.update { it.copy(message = error.message ?: "Aura could not save Option 3.") }
        } finally {
            _elevenLabsUi.update { it.copy(busy = false) }
        }
    }

    fun setVoiceReplies(enabled: Boolean) = viewModelScope.launch { settings.setVoiceReplies(enabled) }
    fun setSpeechVoice(id: String) = viewModelScope.launch {
        settings.setSpeechVoice(id)
        speaker.selectVoice(id)
    }
    fun setAustrianVoiceDesignStyle(id: String) {
        val style = AustrianVoiceDesignStyle.entries.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            settings.setAustrianVoiceDesignStyle(id)
            val matchingVoiceId = AustrianVoiceStyleSelectionPolicy.speechOptionId(
                voices = _elevenLabsVoiceOptions.value,
                style = style,
            )
            if (matchingVoiceId != null) {
                settings.setSpeechVoice(matchingVoiceId)
                speaker.selectVoice(matchingVoiceId)
                _elevenLabsUi.update {
                    it.copy(message = "Selected Male · Austrian German · ${style.label}. Aura will use this voice for replies.")
                }
            } else {
                _elevenLabsUi.update {
                    val nextStep = if (it.keyConfigured || it.apiKeyDraft.isNotBlank()) {
                        "Create three ${style.label.lowercase()} samples, preview one, then choose Save & select."
                    } else {
                        "Add your ElevenLabs key on this phone, then create three samples and save one."
                    }
                    it.copy(message = "Saved the ${style.label.lowercase()} style. There isn't a matching saved Austrian voice yet, so Aura's current voice stays selected. $nextStep")
                }
            }
        }
    }
    fun setSpeechVoiceGenderOverride(voiceId: String, gender: String?) = viewModelScope.launch {
        settings.setSpeechVoiceGenderOverride(voiceId, gender)
    }
    fun setSpeechRate(percent: Int) = viewModelScope.launch {
        settings.setSpeechRate(percent)
        speaker.setSpeechRate(percent)
    }
    fun setSpeechPitch(percent: Int) = viewModelScope.launch {
        settings.setSpeechPitch(percent)
        speaker.setSpeechPitch(percent)
    }
    fun applyDeepCinematicVoicePreset() = viewModelScope.launch {
        val maleVoiceId = SpeechVoicePresetPolicy.deeperVoiceId(
            availableVoices = speechVoices.value,
            selectedVoiceId = settingsState.value.speechVoiceId,
        )
        val isElevenLabsVoice = maleVoiceId.startsWith("elevenlabs:")
        settings.setSpeechVoice(maleVoiceId)
        settings.setSpeechRate(94)
        speaker.selectVoice(maleVoiceId)
        speaker.setSpeechRate(94)
        if (!isElevenLabsVoice) {
            settings.setSpeechPitch(88)
            speaker.setSpeechPitch(88)
        }
    }
    fun previewSpeechVoice(voiceId: String? = null) {
        if (_previewingVoiceId.value != null) return
        val previousVoiceId = settingsState.value.speechVoiceId
        val previewVoiceId = voiceId ?: previousVoiceId
        _previewingVoiceId.value = previewVoiceId
        viewModelScope.launch {
            try {
                if (voiceId != null) speaker.selectVoice(voiceId)
                speaker.speakAndWait(AustrianVoiceDesignStyle.SHORT_PREVIEW_TEXT)
            } finally {
                if (voiceId != null) speaker.selectVoice(previousVoiceId)
                _previewingVoiceId.value = null
            }
        }
    }

    private fun voiceTypeOrder(gender: String?): Int = when (gender?.lowercase(Locale.ROOT)) {
        "male" -> 0
        "female" -> 1
        else -> 2
    }

    private fun toSpeechVoiceOption(voice: com.aura.ai.voice.ElevenLabsVoice): SpeechVoiceOption {
        val gender = SpeechVoiceGenderPolicy.classify(voice.name, voice.gender)
        val displayLabel = gender?.replaceFirstChar(Char::uppercase)?.let { "$it voice" } ?: "Voice · gender not provided"
        val accent = voice.accent?.let { " · ${it.replaceFirstChar(Char::uppercase)}" }.orEmpty()
        return SpeechVoiceOption(
            id = "elevenlabs:${voice.id}",
            label = "$displayLabel$accent · ${voice.name} · ElevenLabs",
            requiresNetwork = true,
            gender = gender,
        )
    }

    fun clearLocalHistory() {
        viewModelScope.launch {
            _localHistory.update { it.copy(clearing = true, message = null) }
            val chatCleared = runCatching { messages.clear() }.isSuccess
            val tasksCleared = runCatching { taskHistory.clear() }.isSuccess
            val message = when {
                chatCleared && tasksCleared -> "Chat and task history cleared."
                chatCleared -> "Chat history cleared, but task history could not be cleared."
                tasksCleared -> "Task history cleared, but chat history could not be cleared."
                else -> "Could not clear local history. Try again."
            }
            _localHistory.update { it.copy(clearing = false, message = message) }
        }
    }
}

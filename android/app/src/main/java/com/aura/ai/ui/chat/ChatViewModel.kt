package com.aura.ai.ui.chat

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aura.ai.voice.WakeWordService
import com.aura.ai.agent.AgentEvent
import com.aura.ai.agent.AgentScreen
import com.aura.ai.agent.AgentOrchestrator
import com.aura.ai.agent.MemoryTeachingCommand
import com.aura.ai.agent.AgentPhase
import com.aura.ai.data.local.dao.MessageDao
import com.aura.ai.data.local.entity.MessageEntity
import com.aura.ai.data.local.entity.MessageContextPolicy
import com.aura.ai.data.local.entity.MessageRole
import com.aura.ai.data.remote.ollama.OllamaRepository
import com.aura.ai.data.remote.ollama.OllamaResult
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.AiProvider
import com.aura.ai.ui.settings.OllamaLocalChatStatusPolicy
import com.aura.ai.ui.settings.OllamaModelSelectionPolicy
import com.aura.ai.voice.Speaker
import com.aura.ai.voice.SpeechEvent
import com.aura.ai.voice.SpeechToText
import com.aura.ai.voice.HandsFreeTranscriptMerger
import com.aura.ai.voice.VoiceSpeechSegmenter
import com.aura.ai.voice.state.VoiceState
import com.aura.ai.voice.state.VoiceStateManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val orchestrator: AgentOrchestrator,
    private val settings: SettingsRepository,
    private val ollama: OllamaRepository,
    private val messages: MessageDao,
    private val speech: SpeechToText,
    private val speaker: Speaker,
    @ApplicationContext private val context: Context,
    private val voiceStateManager: VoiceStateManager = VoiceStateManager(),
) : ViewModel() {

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()
    val speechError: StateFlow<String?> = speaker.error
    private val navigationChannel = Channel<AgentScreen>(Channel.BUFFERED)
    val navigationRequests = navigationChannel.receiveAsFlow()
    private val refreshLocalOllamaRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private var runJob: Job? = null
    private var listenJob: Job? = null

    init {
        speaker.init()
        viewModelScope.launch {
            voiceStateManager.currentState.collect { voiceState ->
                _state.update { it.copy(voiceState = voiceState) }
            }
        }
        viewModelScope.launch {
            voiceStateManager.errorMessage.collect { message ->
                _state.update { it.copy(voiceErrorMessage = message) }
            }
        }
        viewModelScope.launch {
            voiceStateManager.transcriptPreview.collect { preview ->
                _state.update { it.copy(voiceTranscriptPreview = preview) }
            }
        }
        viewModelScope.launch {
            messages.observeAll().collect { history ->
                _state.update { current ->
                    if (current.busy) current
                    else {
                        // Room may emit the just-saved messages after the
                        // request has finished. Keep the live trace when
                        // reconciling those rows; their database IDs differ
                        // from the temporary IDs used while streaming.
                        val matchedTurns = current.turns.toMutableList()
                        current.copy(
                            turns = history.map { message ->
                                val isUser = message.role == MessageRole.USER
                                val matchIndex = matchedTurns.indexOfLast { turn ->
                                    turn.isUser == isUser && turn.text == message.content
                                }
                                val trace = if (matchIndex >= 0) {
                                    matchedTurns.removeAt(matchIndex).trace
                                } else {
                                    emptyList()
                                }
                                ChatTurn(
                                    id = message.id,
                                    isUser = isUser,
                                    text = message.content,
                                    trace = trace,
                                    error = MessageContextPolicy.isFailedAssistant(message.role, message.traceJson),
                                    interrupted = MessageContextPolicy.isInterruptedAssistant(message.role, message.traceJson),
                                )
                            },
                            historyLoaded = true,
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            settings.settings.collect { s ->
                if (s.wakeWordEnabled && !s.voiceRepliesEnabled) {
                    settings.setVoiceReplies(true)
                }
                speaker.selectVoice(s.speechVoiceId)
                speaker.setSpeechRate(s.speechRatePercent)
                speaker.setSpeechPitch(s.speechPitchPercent)
                val routeLabels = mapOf(
                    AiProvider.OLLAMA to s.selectedModel?.takeIf { it.isNotBlank() }?.let { "PC model · $it" },
                    AiProvider.OLLAMA_CLOUD to s.ollamaCloudModel
                        .takeIf { it.isNotBlank() && settings.hasOllamaCloudApiKey() }
                        ?.let { "Ollama Cloud · $it" },
                    AiProvider.OPENAI_COMPATIBLE to s.cloudModel
                        .takeIf { it.isNotBlank() && settings.hasCloudApiKey() }
                        ?.let { "cloud · $it" },
                )
                val providerOrder = if (s.automaticProviderFallback) {
                    listOf(s.aiProvider, AiProvider.OLLAMA, AiProvider.OLLAMA_CLOUD, AiProvider.OPENAI_COMPATIBLE).distinct()
                } else {
                    listOf(s.aiProvider)
                }
                val availableRoute = providerOrder
                    .mapNotNull { provider -> routeLabels[provider]?.let { provider to it } }
                    .firstOrNull()
                val ready = availableRoute != null
                val modelLabel = availableRoute?.let { (provider, label) ->
                    if (provider == s.aiProvider) label else "Auto fallback · $label"
                }
                val cloudFallbackConfigured = s.automaticProviderFallback && (
                    (s.ollamaCloudModel.isNotBlank() && settings.hasOllamaCloudApiKey()) ||
                        (s.cloudModel.isNotBlank() && settings.hasCloudApiKey())
                    )
                _state.update {
                    it.copy(
                        modelReady = ready,
                        modelName = modelLabel,
                        cloudFallbackConfigured = cloudFallbackConfigured,
                        wakeWordEnabled = s.wakeWordEnabled,
                        // Hands-free is a spoken conversation mode. Do not let an
                        // old silent-replies preference leave it listening with
                        // no audible acknowledgement or answer.
                        voiceRepliesEnabled = s.voiceRepliesEnabled || s.wakeWordEnabled,
                        providerSetupMessage = if (ready) null else if (s.automaticProviderFallback) {
                            "No model provider is configured. To use a PC model, start Ollama on the PC and refresh Aura’s model list. For automatic cloud fallback, save a cloud model and API key in Aura on this phone."
                        } else when (s.aiProvider) {
                            AiProvider.OLLAMA -> "No PC model is selected. Start Ollama on the PC, then refresh the model list in Settings."
                            AiProvider.OLLAMA_CLOUD -> "Ollama Cloud setup is incomplete. Save its model and API key in Aura Settings."
                            AiProvider.OPENAI_COMPATIBLE -> "Cloud model setup is incomplete. Save its model and API key in Aura Settings."
                        },
                    )
                }
            }
        }
        viewModelScope.launch {
            combine(
                settings.settings
                    .map { saved ->
                        val hasCloudFallback = saved.automaticProviderFallback && (
                            (saved.ollamaCloudModel.isNotBlank() && settings.hasOllamaCloudApiKey()) ||
                                (saved.cloudModel.isNotBlank() && settings.hasCloudApiKey())
                            )
                        Triple(saved.aiProvider, saved.ollamaBaseUrl, saved.selectedModel) to hasCloudFallback
                    }
                    .distinctUntilChanged(),
                refreshLocalOllamaRequests.onStart { emit(Unit) },
            ) { savedRoute, _ -> savedRoute }
                .collectLatest { (savedRoute, hasCloudFallback) ->
                    val (provider, baseUrl, selectedModel) = savedRoute
                    if (provider != AiProvider.OLLAMA) {
                        _state.update {
                            it.copy(localOllamaConnectionStatus = LocalOllamaConnectionStatus.NOT_SELECTED)
                        }
                        return@collectLatest
                    }

                    _state.update {
                        it.copy(
                            localOllamaConnectionStatus = LocalOllamaConnectionStatus.CHECKING,
                            providerSetupMessage = if (hasCloudFallback) null else it.providerSetupMessage,
                        )
                    }
                    val result = try {
                        ollama.listModels(baseUrl)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                    val installedModels = (result as? OllamaResult.Success)?.value
                    val resolvedModel = installedModels?.let {
                        OllamaModelSelectionPolicy.resolve(it, selectedModel)
                    }
                    if (resolvedModel != null && resolvedModel != selectedModel) {
                        val previousChoice = selectedModel?.takeIf(String::isNotBlank)
                            ?: "no model was selected"
                        val notice = "The PC doesn't list $previousChoice. Aura switched to the installed $resolvedModel model."
                        _state.update {
                            it.copy(
                                modelReady = true,
                                modelName = "PC model · $resolvedModel",
                                localOllamaConnectionStatus = LocalOllamaConnectionStatus.CONNECTED,
                                providerSetupMessage = null,
                                banner = notice,
                            )
                        }
                        try {
                            settings.setModel(resolvedModel)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            _state.update {
                                it.copy(
                                    modelReady = false,
                                    modelName = null,
                                    localOllamaConnectionStatus = LocalOllamaConnectionStatus.MODEL_MISSING,
                                    providerSetupMessage = "Aura found $resolvedModel on the PC but couldn't save it as the active model: ${error.message ?: "storage error"}",
                                )
                            }
                        }
                        return@collectLatest
                    }
                    val status = when (result) {
                        is OllamaResult.Success -> if (
                            !selectedModel.isNullOrBlank() &&
                                OllamaModelSelectionPolicy.isAvailable(result.value, selectedModel)
                        ) {
                            LocalOllamaConnectionStatus.CONNECTED
                        } else {
                            LocalOllamaConnectionStatus.MODEL_MISSING
                        }
                        is OllamaResult.Failure, null -> LocalOllamaConnectionStatus.UNREACHABLE
                    }
                    val message = when (status) {
                        LocalOllamaConnectionStatus.CONNECTED -> null
                        LocalOllamaConnectionStatus.MODEL_MISSING ->
                            OllamaLocalChatStatusPolicy.missingModelMessage(baseUrl, selectedModel)
                        LocalOllamaConnectionStatus.UNREACHABLE ->
                            "${(result as? OllamaResult.Failure)?.error?.message ?: "Aura could not check Ollama at $baseUrl."} Make sure the PC is on, Aura's Ollama server is running, and both devices are on the same Wi-Fi."
                        else -> null
                    }
                    _state.update {
                        it.copy(
                            localOllamaConnectionStatus = status,
                            providerSetupMessage = when (status) {
                                LocalOllamaConnectionStatus.CONNECTED -> null
                                LocalOllamaConnectionStatus.MODEL_MISSING,
                                LocalOllamaConnectionStatus.UNREACHABLE -> if (hasCloudFallback) it.providerSetupMessage else message
                                else -> it.providerSetupMessage
                            },
                        )
                    }
                }
        }
        viewModelScope.launch {
            speaker.isSpeaking.collect { sp -> _state.update { it.copy(speaking = sp) } }
        }
    }

    /** Refresh the local model badge after returning from the PC/Ollama app or Settings. */
    fun refreshLocalOllamaStatus() {
        refreshLocalOllamaRequests.tryEmit(Unit)
    }

    fun onInputChange(value: String) = _state.update { it.copy(input = value) }

    fun setWakeWordEnabled(enabled: Boolean) = viewModelScope.launch {
        if (enabled) {
            settings.setWakeWord(true)
            settings.setVoiceReplies(true)
            _state.update { it.copy(voiceRepliesEnabled = true) }
            runCatching { WakeWordService.start(context) }
                .onSuccess {
                    // The live voice status already reports when the listener is ready.
                    // Clear any previous transient banner instead of leaving a stale
                    // “starting” message beside the current service status.
                    _state.update { it.copy(banner = null) }
                }
                .onFailure { error ->
                    settings.setWakeWord(false)
                    _state.update { it.copy(banner = "Aura could not start hands-free: ${error.message ?: "check microphone access"}") }
                }
        } else {
            settings.setWakeWord(false)
            WakeWordService.stop(context)
            _state.update { it.copy(banner = "Hands-free is off.") }
        }
    }

    fun activateFromWakePhrase(command: String?) {
        viewModelScope.launch {
            state.first { it.historyLoaded }
            if (command.isNullOrBlank()) startListening() else sendVoice(command)
        }
    }

    fun send(text: String = _state.value.input) {
        submit(text, voiceMode = false)
    }

    private fun sendVoice(text: String) {
        submit(text, voiceMode = true)
    }

    private fun submit(text: String, voiceMode: Boolean) {
        val prompt = text.trim()
        if (prompt.isEmpty() || _state.value.busy) return
        if (!_state.value.historyLoaded) return

        val history = conversationHistory(_state.value.turns)

        val userTurn = ChatTurn(id = System.nanoTime(), isUser = true, text = prompt)
        val assistantId = System.nanoTime() + 1
        val assistantTurn = ChatTurn(id = assistantId, isUser = false, text = "", streaming = true)

        _state.update {
            it.copy(
                turns = it.turns + userTurn + assistantTurn,
                input = "",
                busy = true,
            )
        }

        startRequest(prompt, history, assistantId, persistUserMessage = true, voiceMode = voiceMode)
    }

    fun retry(assistantTurnId: Long) {
        if (_state.value.busy || !_state.value.historyLoaded) return
        val turns = _state.value.turns
        val failedIndex = turns.indexOfFirst { it.id == assistantTurnId && !it.isUser && it.error }
        if (failedIndex < 0) return
        val userIndex = turns.subList(0, failedIndex).indexOfLast { it.isUser }
        if (userIndex < 0) return
        val prompt = turns[userIndex].text.trim()
        if (prompt.isBlank()) return

        val history = conversationHistory(turns.take(userIndex))
        val assistantId = System.nanoTime()
        _state.update {
            it.copy(
                turns = it.turns + ChatTurn(id = assistantId, isUser = false, text = "", streaming = true),
                busy = true,
            )
        }
        startRequest(prompt, history, assistantId, persistUserMessage = false, voiceMode = false)
    }

    private fun conversationHistory(turns: List<ChatTurn>): List<Pair<String, String>> = turns
        .filter { !it.streaming && !it.error && it.text.isNotBlank() }
        .takeLast(MAX_HISTORY_MESSAGES)
        .map { turn -> (if (turn.isUser) "user" else "assistant") to turn.text }

    private fun startRequest(
        prompt: String,
        history: List<Pair<String, String>>,
        assistantId: Long,
        persistUserMessage: Boolean,
        voiceMode: Boolean,
    ) {
        runJob?.cancel()
        runJob = viewModelScope.launch {
            var responseCompleted = false
            var voicePlaybackFailure: String? = null
            var speechGeneration = 0
            var queuedVoiceSpeech = false
            var sawVoiceTokens = false
            val pendingVoiceSpeech = StringBuilder()
            val speechQueue = if (voiceMode) Channel<Pair<Int, String>>(Channel.UNLIMITED) else null
            val speechJob = speechQueue?.let { queue ->
                launch {
                    for ((generation, segment) in queue) {
                        if (generation != speechGeneration) continue
                        try {
                            val playbackCompleted = speaker.speakAndWait(segment, queue = true)
                            if (!playbackCompleted && generation == speechGeneration) {
                                voicePlaybackFailure = runCatching { speaker.error.value }.getOrNull()
                                    ?: "The phone's speech engine did not complete this reply."
                                speaker.stop()
                                break
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            voicePlaybackFailure = error.message ?: "The phone's speech engine stopped unexpectedly."
                            speaker.stop()
                            break
                        }
                    }
                }
            }

            fun queueReadyVoiceSpeech(flush: Boolean = false) {
                if (voicePlaybackFailure != null) return
                val segments = VoiceSpeechSegmenter.takeReadySegments(pendingVoiceSpeech, flush)
                segments.forEach { segment ->
                    speechQueue?.trySend(speechGeneration to segment)
                    queuedVoiceSpeech = true
                }
            }

            try {
                val requestSettings = settings.settings.first()
                if (requestSettings.wakeWordEnabled) WakeWordService.stop(context)
                if (persistUserMessage) {
                    messages.insert(
                        MessageEntity(
                            role = MessageRole.USER,
                            content = MemoryTeachingCommand.redactForHistory(prompt),
                        ),
                    )
                }
                val responseFlow = if (voiceMode) {
                    orchestrator.runVoice(prompt, history)
                } else {
                    orchestrator.run(prompt, history)
                }
                responseFlow.collect { event ->
                    if (event is AgentEvent.Acknowledgement) {
                        val spoke = try {
                            if (voiceMode) speaker.speakAndWait(event.text) else false
                        } catch (cancelled: CancellationException) {
                            event.spoken.cancel(cancelled)
                            throw cancelled
                        } catch (error: Exception) {
                            _state.update { it.copy(banner = "Aura couldn't speak the action acknowledgement: ${error.message ?: "check speech output settings"}") }
                            false
                        }
                        event.spoken.complete(spoke)
                    }
                    if (voiceMode && requestSettings.voiceRepliesEnabled) {
                        when (event) {
                            is AgentEvent.Token -> {
                                sawVoiceTokens = true
                                pendingVoiceSpeech.append(event.text)
                                queueReadyVoiceSpeech()
                            }
                            is AgentEvent.Answer -> {
                                if (!sawVoiceTokens) pendingVoiceSpeech.append(event.text)
                                queueReadyVoiceSpeech(flush = true)
                            }
                            AgentEvent.ResetPartialAnswer -> {
                                speechGeneration += 1
                                queuedVoiceSpeech = false
                                sawVoiceTokens = false
                                pendingVoiceSpeech.setLength(0)
                                speaker.stop()
                            }
                            else -> Unit
                        }
                    }
                    applyEvent(assistantId, event)
                }
                val finalText = _state.value.turns.firstOrNull { it.id == assistantId }?.text.orEmpty()
                val finalTurn = _state.value.turns.firstOrNull { it.id == assistantId }
                responseCompleted = true
                persistAssistantMessage(finalText, failed = finalTurn?.error == true)
                if (voiceMode) {
                    if (requestSettings.voiceRepliesEnabled) {
                        if (!queuedVoiceSpeech && pendingVoiceSpeech.isEmpty()) pendingVoiceSpeech.append(finalText)
                        queueReadyVoiceSpeech(flush = true)
                    }
                    speechQueue?.close()
                    speechJob?.join()
                    voicePlaybackFailure?.let { failure ->
                        _state.update { it.copy(banner = "The reply is ready, but Aura couldn't speak it: $failure") }
                    }
                } else if (requestSettings.voiceRepliesEnabled && finalText.isNotBlank()) {
                    // Keep the wake listener stopped until the reply is finished. The
                    // fire-and-forget path restarted it while TTS was still playing,
                    // which let the standby recognizer hear Aura's own voice.
                    var playbackFailure: String? = null
                    val playbackCompleted = try {
                        speaker.speakAndWait(finalText)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        playbackFailure = error.message
                        false
                    }
                    if (!playbackCompleted) {
                        val failure = playbackFailure
                            ?: runCatching { speaker.error.value }.getOrNull()
                            ?: "The phone's speech engine did not complete this reply."
                        _state.update {
                            it.copy(banner = "The reply is ready, but Aura couldn't speak it: $failure")
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                speechGeneration += 1
                speechQueue?.cancel()
                speechJob?.cancel()
                if (voiceMode) speaker.stop()
                if (!responseCompleted) {
                    val partialText = _state.value.turns.firstOrNull { it.id == assistantId }?.text.orEmpty()
                    val interruptedText = partialText.takeIf(String::isNotBlank)
                        ?.plus("\n\nResponse stopped. Completed tool actions are not undone.")
                        ?: "Stopped by you. Any tool action that completed before stopping was not undone."
                    _state.update { current ->
                        current.copy(
                            turns = current.turns.map { turn ->
                                if (turn.id != assistantId) turn
                                else turn.copy(
                                    text = interruptedText,
                                    error = false,
                                    streaming = false,
                                )
                            },
                        )
                    }
                    withContext(NonCancellable) {
                        runCatching {
                            messages.insert(MessageEntity(role = MessageRole.ASSISTANT, content = interruptedText))
                        }
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                val failureMessage = error.message ?: "The request stopped before T1000 could finish."
                applyEvent(assistantId, AgentEvent.Failed(failureMessage))
                val visibleText = _state.value.turns.firstOrNull { it.id == assistantId }?.text.orEmpty()
                persistAssistantMessage(visibleText, failed = true)
            } finally {
                if (!responseCompleted && speechQueue != null) {
                    speechQueue.cancel()
                    speechJob?.cancel()
                    speaker.stop()
                }
                rearmWakeWordIfEnabled()
                _state.update { st ->
                    st.copy(
                        busy = false,
                        turns = st.turns.map { if (it.id == assistantId) it.copy(streaming = false) else it },
                    )
                }
            }
        }
    }

    fun cancelRequest() {
        if (!_state.value.busy) return
        runJob?.cancel()
    }

    private suspend fun persistAssistantMessage(text: String, failed: Boolean) {
        if (text.isBlank()) return
        withContext(NonCancellable) {
            runCatching {
                messages.insert(
                    MessageEntity(
                        role = MessageRole.ASSISTANT,
                        content = text,
                        traceJson = MessageContextPolicy.assistantTrace(failed),
                    ),
                )
            }
        }
    }

    private fun applyEvent(assistantId: Long, event: AgentEvent) {
        if (event is AgentEvent.NavigateToScreen) {
            navigationChannel.trySend(event.screen)
            return
        }
        _state.update { st ->
            val turns = st.turns.toMutableList()
            val idx = turns.indexOfFirst { it.id == assistantId }
            if (idx < 0) return@update st
            var turn = turns[idx]

            fun addTrace(phase: AgentPhase, label: String, status: TraceStatus) {
                // Mark any previously-active line of the same phase as resolved.
                val trace = turn.trace.toMutableList()
                turn = turn.copy(trace = trace + TraceLine(phase, label, status))
            }

            when (event) {
                is AgentEvent.Phase -> addTrace(event.phase, event.detail, TraceStatus.ACTIVE)
                is AgentEvent.Understood -> addTrace(
                    AgentPhase.UNDERSTAND,
                    "Goal: ${event.understanding.goal}",
                    TraceStatus.OK,
                )
                is AgentEvent.Planned -> addTrace(
                    AgentPhase.PLAN,
                    "${event.plan.steps.size} step plan" + if (event.reusedSkill) " (reused a learned skill)" else "",
                    TraceStatus.OK,
                )
                is AgentEvent.StepStarted -> addTrace(
                    AgentPhase.EXECUTE,
                    "→ ${event.step.description}",
                    TraceStatus.ACTIVE,
                )
                is AgentEvent.StepObserved -> addTrace(
                    AgentPhase.EXECUTE,
                    if (event.observation.success) "✓ step ${event.observation.stepIndex}" else "✗ ${event.observation.error}",
                    if (event.observation.success) TraceStatus.OK else TraceStatus.FAIL,
                )
                is AgentEvent.Token -> turn = turn.copy(text = turn.text + event.text)
                AgentEvent.ResetPartialAnswer -> turn = turn.copy(text = "", error = false)
                is AgentEvent.Verified -> addTrace(
                    AgentPhase.VERIFY,
                    if (event.verdict.verified) "Verified against all criteria"
                    else "Not verified: ${event.verdict.unmetCriteria.joinToString("; ")}",
                    if (event.verdict.verified) TraceStatus.OK else TraceStatus.FAIL,
                )
                is AgentEvent.NavigateToScreen -> Unit
                is AgentEvent.Acknowledgement -> Unit
                is AgentEvent.Replan -> addTrace(AgentPhase.PLAN, "Re-planning (attempt ${event.attempt + 1})", TraceStatus.INFO)
                is AgentEvent.Learned -> addTrace(AgentPhase.LEARN, event.note, TraceStatus.INFO)
                is AgentEvent.Answer -> turn = turn.copy(
                    text = if (turn.text.isBlank()) event.text else turn.text,
                    trace = turn.trace.map { line ->
                        if (line.status == TraceStatus.ACTIVE) line.copy(status = TraceStatus.OK) else line
                    },
                )
                is AgentEvent.Failed -> turn = turn.copy(
                    text = if (turn.text.isBlank()) event.message else turn.text,
                    error = true,
                    trace = turn.trace.map { line ->
                        if (line.status == TraceStatus.ACTIVE) line.copy(status = TraceStatus.FAIL) else line
                    },
                )
            }
            turns[idx] = turn
            st.copy(turns = turns)
        }
    }

    // --- Voice input --------------------------------------------------------

    fun toggleListening() {
        if (_state.value.listening) stopListening() else startListening()
    }

    private fun startListening() {
        if (!speech.isAvailable()) {
            _state.update { it.copy(banner = "Speech recognition isn't available on this device.") }
            return
        }
        speaker.stop()
        _state.update { it.copy(listening = true, partialSpeech = "") }
        listenJob?.cancel()
        listenJob = viewModelScope.launch {
            try {
                // stopService() is asynchronous. Do not ask Android's recognizer to
                // open the mic until Aura's persistent Vosk AudioRecord has closed.
                WakeWordService.stopAndAwaitMicrophoneRelease(context)
                var bestPartialHypothesis = ""
                speech.listen().collect { ev ->
                    when (ev) {
                        is SpeechEvent.Partial -> {
                            bestPartialHypothesis = HandsFreeTranscriptMerger.bestPartial(bestPartialHypothesis, ev.text)
                            _state.update { it.copy(partialSpeech = bestPartialHypothesis) }
                        }
                        is SpeechEvent.Final -> {
                            val transcript = HandsFreeTranscriptMerger.selectFinal(ev.alternatives, bestPartialHypothesis)
                            _state.update { it.copy(listening = false, partialSpeech = "") }
                            if (transcript.isNotBlank()) sendVoice(transcript)
                            else {
                                _state.update {
                                    it.copy(banner = "I didn't catch any words. Try again, and check Aura's microphone or speech-language settings if it keeps happening.")
                                }
                                rearmWakeWordIfEnabled()
                            }
                        }
                        is SpeechEvent.Error -> {
                            _state.update {
                                it.copy(listening = false, partialSpeech = "", banner = ev.message)
                            }
                            rearmWakeWordIfEnabled()
                        }
                        // Keep the mic UI active while the recognizer finalizes its transcript.
                        SpeechEvent.EndOfSpeech -> Unit
                        else -> Unit
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        listening = false,
                        partialSpeech = "",
                        banner = error.message ?: "Aura couldn't open the microphone. Try again.",
                    )
                }
                rearmWakeWordIfEnabled()
            }
        }
    }

    private fun stopListening() {
        val stoppedListenJob = listenJob
        listenJob = null
        _state.update { it.copy(listening = false, partialSpeech = "") }
        viewModelScope.launch {
            stoppedListenJob?.cancelAndJoin()
            rearmWakeWordIfEnabled()
        }
    }

    private suspend fun rearmWakeWordIfEnabled() {
        if (settings.settings.first().wakeWordEnabled) {
            runCatching { WakeWordService.start(context) }
                .onFailure { error -> _state.update { state -> state.copy(banner = "Could not restart wake listening: ${error.message ?: "check microphone permission"}") } }
        }
    }

    fun stopSpeaking() = speaker.stop()

    fun dismissBanner() = _state.update { it.copy(banner = null) }

    fun showBanner(message: String) = _state.update { it.copy(banner = message) }

    private companion object {
        const val MAX_HISTORY_MESSAGES = 12
    }
}

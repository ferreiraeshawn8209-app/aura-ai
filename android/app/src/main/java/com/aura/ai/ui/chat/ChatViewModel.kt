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
import com.aura.ai.agent.task.TaskCheckpoint
import com.aura.ai.agent.task.TaskCheckpointStore
import com.aura.ai.agent.ProviderFallbackPolicy
import com.aura.ai.data.local.dao.MessageDao
import com.aura.ai.data.local.entity.MessageEntity
import com.aura.ai.data.local.entity.MessageContextPolicy
import com.aura.ai.data.local.entity.MessageRole
import com.aura.ai.data.local.entity.TaskRunStatus
import com.aura.ai.data.remote.ollama.OllamaRepository
import com.aura.ai.data.remote.ollama.OllamaResult
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.AiProvider
import com.aura.ai.data.settings.T1000Settings
import com.aura.ai.ui.settings.OllamaLocalChatStatusPolicy
import com.aura.ai.ui.settings.OllamaModelSelectionPolicy
import com.aura.ai.voice.Speaker
import com.aura.ai.voice.SpeechEvent
import com.aura.ai.voice.SpeechOutputFallbackPolicy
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
    private val checkpoints: TaskCheckpointStore,
    @ApplicationContext private val context: Context,
    private val voiceStateManager: VoiceStateManager = VoiceStateManager(),
) : ViewModel() {

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()
    private val navigationChannel = Channel<AgentScreen>(Channel.BUFFERED)
    val navigationRequests = navigationChannel.receiveAsFlow()
    private val refreshLocalOllamaRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private var runJob: Job? = null
    private var listenJob: Job? = null

    /** The full saved task behind the resume card; the card only shows a short summary. */
    private var interruptedCheckpoint: TaskCheckpoint? = null

    init {
        speaker.init()
        viewModelScope.launch { refreshInterruptedTask() }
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
                val configuredModels = ProviderFallbackPolicy.configuredModels(
                    settings = s,
                    cloudKeyConfigured = settings.hasCloudApiKey(),
                    ollamaCloudKeyConfigured = settings.hasOllamaCloudApiKey(),
                )
                val providerOrder = if (s.automaticProviderFallback || s.aiProvider == AiProvider.AUTOMATIC) {
                    ProviderFallbackPolicy.ordered(s.aiProvider, configuredModels).map { it.provider }
                } else {
                    listOf(s.aiProvider)
                }
                val availableRoute = providerOrder.firstNotNullOfOrNull { provider ->
                    configuredModels[provider]
                        ?.takeIf { it.isNotBlank() }
                        ?.let { model -> provider to providerLabel(provider, model) }
                }
                val ready = availableRoute != null
                val modelLabel = availableRoute?.let { (provider, label) ->
                    when {
                        s.aiProvider == AiProvider.AUTOMATIC -> "Automatic · $label"
                        provider == s.aiProvider -> label
                        else -> "Auto fallback · $label"
                    }
                }
                val cloudFallbackConfigured = hostedFallbackConfigured(s, configuredModels)
                // The router records the provider and model that actually answered, so a cloud
                // fallback is shown as itself instead of being presented as the PC model.
                val answeredModel = s.lastResponseModel.trim()
                val answeredProvider = runCatching { AiProvider.valueOf(s.lastResponseProvider) }.getOrNull()
                val lastResponseLabel = answeredModel.takeIf(String::isNotBlank)?.let { model ->
                    "Last reply · ${answeredProvider?.let { providerLabel(it, model) } ?: model}"
                }
                _state.update {
                    it.copy(
                        modelReady = ready,
                        modelName = modelLabel,
                        lastResponseLabel = lastResponseLabel,
                        cloudFallbackConfigured = cloudFallbackConfigured,
                        wakeWordEnabled = s.wakeWordEnabled,
                        // Hands-free is a spoken conversation mode. Do not let an
                        // old silent-replies preference leave it listening with
                        // no audible acknowledgement or answer.
                        voiceRepliesEnabled = s.voiceRepliesEnabled || s.wakeWordEnabled,
                        providerSetupMessage = if (ready) null else if (s.automaticProviderFallback || s.aiProvider == AiProvider.AUTOMATIC) {
                            "No model provider is configured. To use a PC model, start Ollama on the PC and refresh Aura’s model list. For automatic cloud fallback, save a cloud model and API key in Aura on this phone."
                        } else when (s.aiProvider) {
                            AiProvider.AUTOMATIC -> "Automatic routing has no configured cloud model or local Ollama model. Save a provider or connect Ollama in Settings."
                            AiProvider.OLLAMA -> "No PC model is selected. Start Ollama on the PC, then refresh the model list in Settings."
                            AiProvider.LM_STUDIO -> "LM Studio setup is incomplete. Save its server address and model in Aura Settings."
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
                        val hasCloudFallback = hostedFallbackConfigured(
                            saved,
                            ProviderFallbackPolicy.configuredModels(
                                settings = saved,
                                cloudKeyConfigured = settings.hasCloudApiKey(),
                                ollamaCloudKeyConfigured = settings.hasOllamaCloudApiKey(),
                            ),
                        )
                        Triple(saved.aiProvider, saved.ollamaBaseUrl, saved.selectedModel) to hasCloudFallback
                    }
                    .distinctUntilChanged(),
                refreshLocalOllamaRequests.onStart { emit(Unit) },
            ) { savedRoute, _ -> savedRoute }
                .collectLatest { (savedRoute, hasCloudFallback) ->
                    val (provider, baseUrl, selectedModel) = savedRoute
                    if (provider != AiProvider.OLLAMA && provider != AiProvider.AUTOMATIC) {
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
                    // A saved model the PC no longer lists resolves to null. Aura reports that and
                    // keeps the owner's choice instead of answering with a different model. The only
                    // value resolve still returns here is the same model under its canonical tag
                    // (for example qwen3:4b -> qwen3:4b-q4_K_M), so saving it changes the spelling,
                    // not the model.
                    val installedModels = (result as? OllamaResult.Success)?.value
                    val resolvedModel = installedModels?.let {
                        OllamaModelSelectionPolicy.resolve(it, selectedModel)
                    }
                    if (resolvedModel != null && resolvedModel != selectedModel) {
                        settings.setModel(resolvedModel)
                        _state.update { it.copy(modelName = providerLabel(AiProvider.OLLAMA, resolvedModel)) }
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
                            OllamaLocalChatStatusPolicy.missingModelMessage(
                                baseUrl = baseUrl,
                                selectedModel = selectedModel,
                                installedModels = installedModels?.map { it.name }.orEmpty(),
                            )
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

    /**
     * Offer a task that started before the last app close. Only a run that never finished is
     * offered; completed, failed, stopped and discarded runs are not.
     */
    private suspend fun refreshInterruptedTask() {
        // While a run is in flight its own row is RUNNING, so it must not be offered back to the
        // owner as an interrupted task.
        if (_state.value.busy) return
        val checkpoint = runCatching { checkpoints.findInterrupted() }.getOrNull()
        interruptedCheckpoint = checkpoint
        _state.update { current ->
            current.copy(
                interruptedTask = checkpoint?.let { saved ->
                    InterruptedTaskUi(
                        taskId = saved.taskId,
                        request = saved.request,
                        objective = saved.objective.ifBlank { saved.request },
                        progress = saved.progressText(),
                    )
                },
            )
        }
    }

    /** Continue the interrupted task from its last finished step. */
    fun resumeInterruptedTask() {
        val checkpoint = interruptedCheckpoint ?: return
        if (_state.value.busy || !_state.value.historyLoaded) return
        val assistantId = System.nanoTime()
        _state.update {
            it.copy(
                interruptedTask = null,
                busy = true,
                turns = it.turns + ChatTurn(id = assistantId, isUser = false, text = "", streaming = true),
            )
        }
        runJob = viewModelScope.launch {
            var completed = false
            try {
                orchestrator.resume(checkpoint).collect { event -> applyEvent(assistantId, event) }
                val finalText = _state.value.turns.firstOrNull { it.id == assistantId }?.text.orEmpty()
                val failed = _state.value.turns.firstOrNull { it.id == assistantId }?.error == true
                completed = true
                persistAssistantMessage(finalText, failed = failed)
            } catch (cancelled: CancellationException) {
                val partial = _state.value.turns.firstOrNull { it.id == assistantId }?.text.orEmpty()
                val stopped = partial.takeIf(String::isNotBlank)
                    ?.plus("\n\nResume stopped. Completed actions are not undone.")
                    ?: "Resume stopped. Completed actions are not undone."
                _state.update { current ->
                    current.copy(
                        turns = current.turns.map { turn ->
                            if (turn.id == assistantId) turn.copy(text = stopped, streaming = false, error = false) else turn
                        },
                    )
                }
                withContext(NonCancellable) {
                    runCatching { messages.insert(MessageEntity(role = MessageRole.ASSISTANT, content = stopped)) }
                }
                throw cancelled
            } catch (error: Exception) {
                applyEvent(assistantId, AgentEvent.Failed(error.message ?: "The resumed task stopped before it finished."))
                val visible = _state.value.turns.firstOrNull { it.id == assistantId }?.text.orEmpty()
                persistAssistantMessage(visible, failed = true)
            } finally {
                rearmWakeWordIfEnabled()
                _state.update { st ->
                    st.copy(busy = false, turns = st.turns.map { if (it.id == assistantId) it.copy(streaming = false) else it })
                }
                if (completed) refreshInterruptedTask()
            }
        }
    }

    /** The owner does not want this task continued; the saved row is kept but retired. */
    fun discardInterruptedTask() {
        val checkpoint = interruptedCheckpoint ?: return
        interruptedCheckpoint = null
        _state.update { it.copy(interruptedTask = null) }
        viewModelScope.launch {
            runCatching { checkpoints.retire(checkpoint.taskId, TaskRunStatus.DISCARDED) }
            refreshInterruptedTask()
        }
    }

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
                providerFallbackNote = null,
                speechNote = null,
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
                speechNote = null,
            )
        }
        startRequest(prompt, history, assistantId, persistUserMessage = false, voiceMode = false)
    }

    private fun conversationHistory(turns: List<ChatTurn>): List<Pair<String, String>> = turns
        .filter { !it.streaming && !it.error && it.text.isNotBlank() }
        .takeLast(MAX_HISTORY_MESSAGES)
        .map { turn -> (if (turn.isUser) "user" else "assistant") to turn.text }

    private fun providerLabel(provider: AiProvider, model: String): String = when (provider) {
        AiProvider.OLLAMA -> "PC model · $model"
        AiProvider.LM_STUDIO -> "LM Studio · $model"
        AiProvider.OLLAMA_CLOUD -> "Ollama Cloud · $model"
        AiProvider.OPENAI_COMPATIBLE -> "cloud · $model"
        AiProvider.AUTOMATIC -> "Automatic · $model"
    }

    private fun hostedFallbackConfigured(
        settings: T1000Settings,
        configuredModels: Map<AiProvider, String?>,
    ): Boolean = settings.automaticProviderFallback && (
        configuredModels[AiProvider.OLLAMA_CLOUD].orEmpty().isNotBlank() ||
            configuredModels[AiProvider.OPENAI_COMPATIBLE].orEmpty().isNotBlank()
        )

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
                    if (event is AgentEvent.ProviderFallback) {
                        val hosted = if (event.hosted) " The request will be sent to a hosted provider and may incur charges." else ""
                        _state.update { current ->
                            current.copy(
                                providerFallbackNote =
                                "${event.failedProvider} did not answer. Using ${event.nextProvider}.$hosted",
                            )
                        }
                    }
                    if (event is AgentEvent.Acknowledgement) {
                        val spoke = try {
                            if (voiceMode) speaker.speakAndWait(event.text) else false
                        } catch (cancelled: CancellationException) {
                            event.spoken.cancel(cancelled)
                            throw cancelled
                        } catch (error: Exception) {
                            _state.update { it.copy(speechNote = SPEECH_FAILED_NOTE) }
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
                    noteSpeechOutcome(completed = voicePlaybackFailure == null)
                } else if (requestSettings.voiceRepliesEnabled && finalText.isNotBlank()) {
                    // Keep the wake listener stopped until the reply is finished. The
                    // fire-and-forget path restarted it while TTS was still playing,
                    // which let the standby recognizer hear Aura's own voice.
                    val playbackCompleted = try {
                        speaker.speakAndWait(finalText)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        false
                    }
                    noteSpeechOutcome(completed = playbackCompleted)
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
                // A run that ended before it finished leaves a resumable row behind.
                refreshInterruptedTask()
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
                // A provider switch is not a conversation step. It is shown as one line above
                // the transcript, with the reason kept for the Details dialog.
                is AgentEvent.ProviderFallback -> Unit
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
            var bestPartialHypothesis = ""
            try {
                // stopService() is asynchronous. Do not ask Android's recognizer to
                // open the mic until Aura's persistent Vosk AudioRecord has closed.
                WakeWordService.stopAndAwaitMicrophoneRelease(context)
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
                                // Preserve the recognizer's last partial hypothesis so a
                                // failed capture still shows what Aura actually heard.
                                it.copy(
                                    listening = false,
                                    partialSpeech = bestPartialHypothesis,
                                    banner = ev.message,
                                )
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
                        partialSpeech = bestPartialHypothesis,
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

    /**
     * Speech problems are one quiet line, never a card and never the provider's error text.
     * The provider detail stays in Voice settings, where the key is managed.
     */
    private fun noteSpeechOutcome(completed: Boolean) {
        val note = when {
            !completed -> SPEECH_FAILED_NOTE
            speaker.usedPhoneVoiceFallback() -> SpeechOutputFallbackPolicy.phoneVoiceFallback()
            else -> null
        }
        _state.update { it.copy(speechNote = note) }
    }

    private companion object {
        const val MAX_HISTORY_MESSAGES = 12
        const val SPEECH_FAILED_NOTE =
            "Aura couldn't speak this reply. Check Voice output in Aura Settings."
    }
}

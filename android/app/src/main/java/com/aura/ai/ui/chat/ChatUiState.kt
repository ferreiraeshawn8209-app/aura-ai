package com.aura.ai.ui.chat

import com.aura.ai.agent.AgentPhase
import com.aura.ai.voice.state.VoiceState

/** A rendered chat bubble. Assistant turns carry a live trace of the agent loop. */
data class ChatTurn(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val trace: List<TraceLine> = emptyList(),
    val streaming: Boolean = false,
    val error: Boolean = false,
    val interrupted: Boolean = false,
)

data class TraceLine(
    val phase: AgentPhase,
    val label: String,
    val status: TraceStatus = TraceStatus.ACTIVE,
)

enum class TraceStatus { ACTIVE, OK, FAIL, INFO }

enum class LocalOllamaConnectionStatus {
    NOT_SELECTED,
    CHECKING,
    CONNECTED,
    MODEL_MISSING,
    UNREACHABLE,
}

data class ChatUiState(
    val turns: List<ChatTurn> = emptyList(),
    val input: String = "",
    val busy: Boolean = false,
    val listening: Boolean = false,
    val partialSpeech: String = "",
    val speaking: Boolean = false,
    val historyLoaded: Boolean = false,
    val modelReady: Boolean = false,
    val modelName: String? = null,
    /** Provider and model that actually answered the most recent reply. */
    val lastResponseLabel: String? = null,
    val localOllamaConnectionStatus: LocalOllamaConnectionStatus = LocalOllamaConnectionStatus.NOT_SELECTED,
    val cloudFallbackConfigured: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val voiceState: VoiceState = VoiceState.INACTIVE,
    val voiceErrorMessage: String? = null,
    val voiceTranscriptPreview: String = "",
    val voiceRepliesEnabled: Boolean = true,
    val providerSetupMessage: String? = null,
    val banner: String? = null,
)

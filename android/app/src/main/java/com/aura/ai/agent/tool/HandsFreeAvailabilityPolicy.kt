package com.aura.ai.agent.tool

import com.aura.ai.voice.state.VoiceState

/** Separates a service start request from a listener that has actually reached a usable state. */
internal object HandsFreeAvailabilityPolicy {
    fun isReady(state: VoiceState): Boolean = state in READY_STATES

    fun isStartupFailure(state: VoiceState): Boolean = state == VoiceState.ERROR

    fun shouldDeferStopUntilReplyEnds(state: VoiceState): Boolean = state in setOf(
        VoiceState.PROCESSING,
        VoiceState.SPEAKING,
        VoiceState.INTERRUPTED,
    )

    private val READY_STATES = setOf(
        VoiceState.STANDBY,
        VoiceState.WAKE_WORD_DETECTED,
        VoiceState.LISTENING,
        VoiceState.PROCESSING,
        VoiceState.SPEAKING,
        VoiceState.INTERRUPTED,
    )
}

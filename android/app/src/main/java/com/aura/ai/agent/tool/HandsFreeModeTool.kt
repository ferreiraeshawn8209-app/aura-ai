package com.aura.ai.agent.tool

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.voice.WakeWordService
import com.aura.ai.voice.state.VoiceState
import com.aura.ai.voice.state.VoiceStateManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Controls Aura's own offline wake listener. Android microphone access remains user-controlled. */
class SetHandsFreeModeTool @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val voiceState: VoiceStateManager,
) : Tool {
    override val name = "set_hands_free_mode"
    override val description = "Enable or disable Aura's own Yo, yo, yo hands-free wake listener after the user explicitly asks. Enabling requires Android microphone permission. The listener runs on-device and Android displays its ongoing quiet status notification."
    override val parameters = mapOf("enabled" to "true to enable hands-free wake listening, false to stop it")

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val enabled = args["enabled"]?.toBooleanStrictOrNull()
            ?: return ToolResult(false, "", "Specify enabled as true or false.")

        if (enabled && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return ToolResult(
                false,
                "",
                "Android has not granted Aura microphone access. Grant Microphone permission in Aura's Android app settings, then ask me to enable hands-free again.",
            )
        }

        return try {
            if (enabled) {
                settings.setWakeWord(true)
                val existingState = voiceState.getCurrentState()
                if (HandsFreeAvailabilityPolicy.isReady(existingState)) {
                    return ToolResult(true, "Hands-free is already active. Aura is listening or handling the current voice turn.")
                }
                voiceState.clearError()
                voiceState.transitionTo(VoiceState.STARTING)
                WakeWordService.start(context)
                val readyState = withTimeoutOrNull(READY_TIMEOUT_MS) {
                    voiceState.currentState.first {
                        HandsFreeAvailabilityPolicy.isReady(it) || HandsFreeAvailabilityPolicy.isStartupFailure(it)
                    }
                }
                when {
                    readyState != null && HandsFreeAvailabilityPolicy.isReady(readyState) ->
                        ToolResult(true, "Hands-free is on and Aura's listener is ready. Say Yo, yo, yo when you want to speak.")
                    readyState == VoiceState.ERROR -> {
                        settings.setWakeWord(false)
                        WakeWordService.stop(context)
                        ToolResult(
                            false,
                            "",
                            voiceState.errorMessage.value?.takeIf(String::isNotBlank)
                                ?: "Aura's hands-free listener reported a startup error. Check microphone permission and try again.",
                        )
                    }
                    else -> ToolResult(
                        false,
                        "",
                        "Android accepted the start request, but Aura did not confirm that its listener became ready within ${READY_TIMEOUT_MS / 1_000} seconds. The setting remains on; open Aura to see the listener status.",
                    )
                }
            } else {
                val currentVoiceState = voiceState.getCurrentState()
                settings.setWakeWord(false)
                if (HandsFreeAvailabilityPolicy.shouldDeferStopUntilReplyEnds(currentVoiceState)) {
                    WakeWordService.stopAfterCurrentTurn(context)
                    ToolResult(true, "Hands-free is off. Aura will finish this reply, then stop listening.")
                } else {
                    WakeWordService.stop(context)
                    ToolResult(true, "Hands-free wake listening was stopped and the setting is now off.")
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (enabled) runCatching { settings.setWakeWord(false) }
            ToolResult(false, "", error.message ?: "Android could not change Aura's hands-free mode.")
        }
    }

    private companion object {
        const val READY_TIMEOUT_MS = 20_000L
    }
}

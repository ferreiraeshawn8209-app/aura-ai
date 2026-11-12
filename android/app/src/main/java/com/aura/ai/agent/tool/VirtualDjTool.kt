package com.aura.ai.agent.tool

import com.aura.ai.dj.remote.VirtualDjAction
import com.aura.ai.dj.remote.VirtualDjClient
import javax.inject.Inject

class ControlVirtualDjTool @Inject constructor(
    private val virtualDj: VirtualDjClient,
) : Tool {
    override val name = "control_virtualdj"
    override val description = "Control VirtualDJ Automix on the user's configured PC. Supports start_automix, stop_automix, skip_track, pause, resume, mix_now, and queue_selected_tracks. Queueing adds tracks already selected in VirtualDJ's PC browser. Requires the VirtualDJ Network Control plugin on the same Wi-Fi network."
    override val parameters = mapOf("action" to "One supported VirtualDJ action")

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val action = VirtualDjAction.entries.firstOrNull { it.id == args["action"]?.trim()?.lowercase() }
            ?: return ToolResult(false, "", "Choose start_automix, stop_automix, skip_track, pause, resume, mix_now, or queue_selected_tracks.")
        return virtualDj.perform(action).fold(
            onSuccess = { ToolResult(true, it) },
            onFailure = { error -> ToolResult(false, "", error.message ?: "Could not control VirtualDJ.") },
        )
    }
}

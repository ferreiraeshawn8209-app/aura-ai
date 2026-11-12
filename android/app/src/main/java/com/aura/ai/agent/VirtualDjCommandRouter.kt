package com.aura.ai.agent

/** Direct command routing for the user's configured VirtualDJ installation. */
internal object VirtualDjCommandRouter {
    private val mentionsVirtualDj = Regex("\\b(?:virtual\\s*dj|vdj\\s*8?)\\b", RegexOption.IGNORE_CASE)

    fun route(text: String): PlanStep? {
        val request = text.trim()
        if (!mentionsVirtualDj.containsMatchIn(request)) return null
        val action = when {
            Regex("\\b(skip|next track|skip track)\\b", RegexOption.IGNORE_CASE).containsMatchIn(request) -> "skip_track"
            Regex("\\b(stop|end|turn off)\\b.*\\b(automix|mix|set|dj)\\b|\\b(stop|end)\\b.*\\bvirtual\\s*dj\\b", RegexOption.IGNORE_CASE).containsMatchIn(request) -> "stop_automix"
            Regex("\\b(pause|hold)\\b", RegexOption.IGNORE_CASE).containsMatchIn(request) -> "pause"
            Regex("\\b(resume|continue|unpause)\\b", RegexOption.IGNORE_CASE).containsMatchIn(request) -> "resume"
            Regex("\\bmix now\\b", RegexOption.IGNORE_CASE).containsMatchIn(request) -> "mix_now"
            Regex("\\b(queue|add)\\b.*\\b(selected|checked)\\b.*\\b(tracks?|songs?|browser|automix|playlist)\\b|\\b(selected|checked)\\b.*\\b(tracks?|songs?)\\b.*\\b(queue|add|automix|playlist)\\b", RegexOption.IGNORE_CASE).containsMatchIn(request) -> "queue_selected_tracks"
            Regex("\\b(start|begin|run|play|dj|automix)\\b", RegexOption.IGNORE_CASE).containsMatchIn(request) -> "start_automix"
            else -> return null
        }
        return PlanStep(
            index = 0,
            description = "Control the requested VirtualDJ action",
            tool = "control_virtualdj",
            args = mapOf("action" to action),
            verify = "VirtualDJ confirms the requested remote action or reports why it could not run",
        )
    }
}

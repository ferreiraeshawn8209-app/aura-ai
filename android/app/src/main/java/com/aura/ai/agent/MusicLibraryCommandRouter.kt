package com.aura.ai.agent

/** Keeps music-library actions from being mistaken for installed-app security commands. */
internal object MusicLibraryCommandRouter {
    private val musicTarget = Regex("\\b(music|songs?|tracks?|audio)\\b", RegexOption.IGNORE_CASE)
    private val duplicateTarget = Regex("\\b(duplicate|duplicates)\\b", RegexOption.IGNORE_CASE)

    fun route(request: String): PlanStep? {
        val text = request.trim()
        if (!musicTarget.containsMatchIn(text)) return null

        if (duplicateTarget.containsMatchIn(text) &&
            Regex("\\b(remove|delete|erase|clean\\s+up)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
        ) {
            return PlanStep(
                0,
                "Remove extra files only from exact duplicate music groups, then verify the scan",
                "manage_music_library",
                mapOf("action" to "remove_duplicates"),
                "The selected folder is rescanned and any skipped or remaining duplicate files are reported",
            )
        }

        if (duplicateTarget.containsMatchIn(text) &&
            Regex("\\b(find|scan|check|show)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
        ) {
            return PlanStep(
                0,
                "Scan the selected music folder for exact duplicate files",
                "manage_music_library",
                mapOf("action" to "scan_duplicates"),
                "Duplicate files are identified by matching their contents",
            )
        }

        if (Regex("\\b(organize|organise|sort)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            return PlanStep(
                0,
                "Organize the selected music folder by genre",
                "manage_music_library",
                mapOf("action" to "organize_by_genre"),
                "Files are moved using embedded genre metadata; exact duplicate scanning remains a separate user-requested operation",
            )
        }
        return null
    }
}

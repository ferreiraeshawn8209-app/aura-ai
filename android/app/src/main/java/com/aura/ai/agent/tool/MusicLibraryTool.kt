package com.aura.ai.agent.tool

import com.aura.ai.music.MusicLibraryManager
import com.aura.ai.music.MusicScanSummary
import com.aura.ai.music.DuplicateRemovalResult
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

class ManageMusicLibraryTool @Inject constructor(
    private val library: MusicLibraryManager,
) : Tool {
    override val name = "manage_music_library"
    override val description = "Scan the user-selected music folder for exact duplicate audio files, remove extra exact duplicates only when the user explicitly requests removal, or organize audio files using embedded genre metadata. Removal rechecks full file hashes immediately before deleting extras. Folder access must first be granted in More > Music Library."
    override val parameters = mapOf("action" to "scan_duplicates, remove_duplicates, or organize_by_genre")

    override suspend fun execute(args: Map<String, String>): ToolResult = when (args["action"]?.trim()?.lowercase()) {
        "scan_duplicates" -> runSafely("Could not scan the selected music folder.") {
            val scan = library.scan()
            val preview = scan.duplicateGroups.take(12).joinToString("\n") { group ->
                "- " + group.joinToString(" = ") { it.name }
            }
            ToolResult(true, buildString {
                append(MusicScanSummary.describe(scan))
                if (preview.isNotBlank()) append("\n$preview")
                if (scan.duplicateCount > 0) append("\nReview and confirm removal in More > Music Library.")
            })
        }
        "remove_duplicates" -> runSafely("Could not remove exact duplicate files from the selected music folder.") {
            val before = library.scan()
            if (before.duplicateCount == 0) {
                ToolResult(true, "No exact duplicate copies were found. ${MusicScanSummary.describe(before)}")
            } else {
                val removal = library.removeExtraDuplicates(before)
                val after = library.scan()
                ToolResult(true, buildString {
                    append("Removed ${removal.removedCount} of ${before.duplicateCount} extra exact duplicate file(s).")
                    if (removal.skippedCount > 0) append(" Skipped ${removal.skippedCount} extra copy/copies because files changed or could not be deleted.")
                    append(" Verification scan: ${MusicScanSummary.describe(after)}")
                })
            }
        }
        "organize_by_genre" -> runSafely("Could not organize the selected music folder.") {
            ToolResult(true, library.organizeByGenre())
        }
        else -> ToolResult(false, "", "Choose scan_duplicates, remove_duplicates, or organize_by_genre.")
    }

    private suspend fun runSafely(fallback: String, action: suspend () -> ToolResult): ToolResult = try {
        action()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        ToolResult(false, "", error.message ?: fallback)
    }
}

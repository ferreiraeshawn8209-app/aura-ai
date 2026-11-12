package com.aura.ai.music

internal object MusicScanSummary {
    fun describe(scan: MusicScan): String = buildString {
        append("Scanned ${scan.files.size} readable audio files; found ${scan.duplicateGroups.size} exact duplicate group(s) and ${scan.duplicateCount} extra copy/copies.")
        if (scan.unreadableCount > 0) {
            append(" Could not read ${scan.unreadableCount} file(s); they weren't included.")
        }
        if (scan.scanLimitReached) {
            append(" The 3,000-file scan limit was reached; some files may not have been checked.")
        }
    }
}

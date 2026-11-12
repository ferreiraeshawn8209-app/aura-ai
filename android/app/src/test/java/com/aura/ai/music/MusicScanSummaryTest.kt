package com.aura.ai.music

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicScanSummaryTest {
    @Test
    fun reportsUnreadableFilesAndIncompleteLimit() {
        val summary = MusicScanSummary.describe(
            MusicScan(
                files = emptyList(),
                duplicateGroups = emptyList(),
                unreadableCount = 4,
                scanLimitReached = true,
            ),
        )

        assertTrue(summary.contains("Could not read 4 file(s)"))
        assertTrue(summary.contains("3,000-file scan limit was reached"))
        assertTrue(summary.contains("0 exact duplicate group(s) and 0 extra copy/copies"))
    }

    @Test
    fun completeReadableScanDoesNotShowWarnings() {
        val summary = MusicScanSummary.describe(
            MusicScan(files = emptyList(), duplicateGroups = emptyList()),
        )

        assertFalse(summary.contains("Could not read"))
        assertFalse(summary.contains("scan limit"))
        assertTrue(summary.contains("0 exact duplicate group(s) and 0 extra copy/copies"))
    }
}

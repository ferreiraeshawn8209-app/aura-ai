package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicLibraryCommandRouterTest {
    @Test
    fun routesExplicitMusicRemovalBeforeGeneralAppRemoval() {
        assertEquals(
            "remove_duplicates",
            MusicLibraryCommandRouter.route("Remove duplicate songs from my music")?.args?.get("action"),
        )
    }

    @Test
    fun routesMusicScanningAndGenreOrganization() {
        assertEquals(
            "scan_duplicates",
            MusicLibraryCommandRouter.route("Scan my music for duplicate songs")?.args?.get("action"),
        )
        assertEquals(
            "organize_by_genre",
            MusicLibraryCommandRouter.route("Sort my songs by genre")?.args?.get("action"),
        )
    }

    @Test
    fun ignoresUnrelatedAppRemovalAndMusicDiscoveryRequests() {
        assertNull(MusicLibraryCommandRouter.route("Remove Spotify"))
        assertNull(MusicLibraryCommandRouter.route("Find music for my gym playlist"))
    }
}

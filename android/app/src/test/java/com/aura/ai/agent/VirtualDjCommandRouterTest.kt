package com.aura.ai.agent

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VirtualDjCommandRouterTest {
    @Test
    fun `routes explicit virtualdj actions`() {
        assertEquals("start_automix", VirtualDjCommandRouter.route("Start Automix in VirtualDJ 8")?.args?.get("action"))
        assertEquals("skip_track", VirtualDjCommandRouter.route("Skip the next track on VDJ 8")?.args?.get("action"))
        assertEquals("pause", VirtualDjCommandRouter.route("Pause VirtualDJ")?.args?.get("action"))
        assertEquals("stop_automix", VirtualDjCommandRouter.route("Stop the Automix set on VirtualDJ")?.args?.get("action"))
    }

    @Test
    fun `routes selected track queue requests without mistaking them for start commands`() {
        assertEquals("queue_selected_tracks", VirtualDjCommandRouter.route("Queue selected tracks in VirtualDJ")?.args?.get("action"))
        assertEquals("queue_selected_tracks", VirtualDjCommandRouter.route("Add my selected songs to the VirtualDJ Automix playlist")?.args?.get("action"))
    }

    @Test
    fun `does not redirect phone DJ requests to the desktop`() {
        assertNull(VirtualDjCommandRouter.route("Start my party DJ set"))
    }
}

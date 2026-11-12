package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InternalScreenCommandRouterTest {
    @Test
    fun routesExplicitT1000ScreenCommands() {
        assertEquals(AgentScreen.SETTINGS, InternalScreenCommandRouter.route("Open T1000 settings"))
        assertEquals(AgentScreen.TRADING, InternalScreenCommandRouter.route("Go to the Trading screen"))
        assertEquals(AgentScreen.MUSIC_LIBRARY, InternalScreenCommandRouter.route("Take me to Music Library"))
        assertEquals(AgentScreen.ASSISTANT_ACCESS, InternalScreenCommandRouter.route("Open permissions"))
    }

    @Test
    fun doesNotCaptureExternalAppOrNavigationCommands() {
        assertNull(InternalScreenCommandRouter.route("Open Spotify"))
        assertNull(InternalScreenCommandRouter.route("Navigate to N1 City Mall"))
        assertNull(InternalScreenCommandRouter.route("Show Settings"))
    }
}

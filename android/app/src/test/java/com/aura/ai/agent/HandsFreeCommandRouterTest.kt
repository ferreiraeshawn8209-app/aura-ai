package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HandsFreeCommandRouterTest {
    @Test
    fun routesExplicitEnableAndDisablePhrases() {
        assertEquals("true", HandsFreeCommandRouter.route("Switch your hands-free mode on")?.args?.get("enabled"))
        assertEquals("true", HandsFreeCommandRouter.route("Enable wake word listening")?.args?.get("enabled"))
        assertEquals("false", HandsFreeCommandRouter.route("Turn handsfree off")?.args?.get("enabled"))
        assertEquals("false", HandsFreeCommandRouter.route("Stop wake phrase detection")?.args?.get("enabled"))
    }

    @Test
    fun ignoresStatusQuestionsAndUnrelatedRequests() {
        assertNull(HandsFreeCommandRouter.route("Is hands-free on?"))
        assertNull(HandsFreeCommandRouter.route("Open Waze"))
        assertNull(HandsFreeCommandRouter.route("Start listening to this song"))
    }
}

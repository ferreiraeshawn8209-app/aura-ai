package com.aura.ai.dj.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class VirtualDjScriptPolicyTest {
    @Test
    fun mixNowAdvancesAutomixWhenAutomixIsRunning() {
        assertEquals("automix_skip", VirtualDjScriptPolicy.mixNow(automixActive = true))
    }

    @Test
    fun mixNowCrossfadesLoadedDecksWhenAutomixIsOff() {
        assertEquals("mix_now", VirtualDjScriptPolicy.mixNow(automixActive = false))
    }
}

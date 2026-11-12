package com.aura.ai.data.remote.ollama

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OllamaKeepAlivePolicyTest {
    @Test
    fun handsFreeKeepsLocalModelWarmForFastFollowUpTurns() {
        assertEquals(
            "10m",
            OllamaKeepAlivePolicy.resolve(
                isCloud = false,
                userPrefersWarmModel = false,
                handsFreeSessionActive = true,
            ),
        )
    }

    @Test
    fun explicitWarmModelPreferenceAppliesOutsideHandsFree() {
        assertEquals(
            "10m",
            OllamaKeepAlivePolicy.resolve(
                isCloud = false,
                userPrefersWarmModel = true,
                handsFreeSessionActive = false,
            ),
        )
    }

    @Test
    fun localModelUnloadsAfterEachReplyWhenWarmModeIsOff() {
        assertEquals(
            "0",
            OllamaKeepAlivePolicy.resolve(
                isCloud = false,
                userPrefersWarmModel = false,
                handsFreeSessionActive = false,
            ),
        )
    }

    @Test
    fun oneShotModelCheckUnloadsEvenWhenHandsFreeNormallyKeepsTheModelWarm() {
        assertEquals(
            "0",
            OllamaKeepAlivePolicy.resolve(
                isCloud = false,
                userPrefersWarmModel = false,
                handsFreeSessionActive = true,
                unloadAfterResponse = true,
            ),
        )
    }

    @Test
    fun cloudRequestsDoNotUseLocalModelKeepAlive() {
        assertNull(
            OllamaKeepAlivePolicy.resolve(
                isCloud = true,
                userPrefersWarmModel = true,
                handsFreeSessionActive = true,
            ),
        )
    }
}

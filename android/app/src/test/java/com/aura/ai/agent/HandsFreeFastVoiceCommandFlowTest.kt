package com.aura.ai.agent

import com.aura.ai.voice.wake.WakePhraseResult
import com.aura.ai.voice.wake.WakePhraseSession
import org.junit.Assert.assertEquals
import org.junit.Test

class HandsFreeFastVoiceCommandFlowTest {
    @Test
    fun `combined wake phrase and spoken arithmetic reach the immediate answer route`() {
        val session = WakePhraseSession()
        val result = session.onFinalResults(
            listOf("Yo, yo, yo, what is five plus five?"),
            preferredCommandMatch = { FastVoiceCommandRouter.answer(it) != null },
        )

        assertEquals(WakePhraseResult.Command("what is five plus five?"), result)
        assertEquals("10", (result as WakePhraseResult.Command).text.let(FastVoiceCommandRouter::answer))
    }

    @Test
    fun `wake phrase followed by a separate command reaches the immediate answer route`() {
        val session = WakePhraseSession()
        assertEquals(WakePhraseResult.AwaitingCommand, session.onFinalResults(listOf("Yo, yo, yo")))

        val result = session.onFinalResults(
            listOf("what is five plus five?"),
            preferredCommandMatch = { FastVoiceCommandRouter.answer(it) != null },
        )

        assertEquals(WakePhraseResult.Command("what is five plus five?"), result)
        assertEquals("10", (result as WakePhraseResult.Command).text.let(FastVoiceCommandRouter::answer))
    }

    @Test
    fun `complete arithmetic preserved from a live wake partial uses the immediate answer route`() {
        val session = WakePhraseSession()
        assertEquals(true, session.onPartialResults("Yo, yo, yo, what is five plus five"))

        val result = session.onFinalResults(
            listOf("Yo, yo, yo"),
            preferredCommandMatch = { FastVoiceCommandRouter.answer(it) != null },
        )

        assertEquals(WakePhraseResult.Command("what is five plus five"), result)
        assertEquals("10", (result as WakePhraseResult.Command).text.let(FastVoiceCommandRouter::answer))
    }
}

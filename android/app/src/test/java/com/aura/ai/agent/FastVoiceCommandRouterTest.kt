package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FastVoiceCommandRouterTest {
    @Test
    fun `answers yo wake phrase arithmetic immediately without a model`() {
        assertEquals("10", FastVoiceCommandRouter.answer("Yo, yo, yo, what is five plus five?"))
        assertEquals("10", FastVoiceCommandRouter.answer("what is 5 plus 5?"))
    }

    @Test
    fun `leaves open ended questions for the selected model`() {
        assertNull(FastVoiceCommandRouter.answer("what should I cook tonight"))
    }
}

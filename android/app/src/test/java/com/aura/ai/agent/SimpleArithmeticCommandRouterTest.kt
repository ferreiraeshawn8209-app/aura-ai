package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SimpleArithmeticCommandRouterTest {
    @Test
    fun `answers spoken arithmetic without a model call`() {
        assertEquals("10", SimpleArithmeticCommandRouter.answer("Yo, yo, yo, what is five plus five?"))
        assertEquals("10", SimpleArithmeticCommandRouter.answer("Yo, yo, yo, can you tell me what is five plus five?"))
        assertEquals("10", SimpleArithmeticCommandRouter.answer("Please tell me five plus five, please."))
        assertEquals("10", SimpleArithmeticCommandRouter.answer("what is the answer to five plus five"))
        assertEquals("10", SimpleArithmeticCommandRouter.answer("Yo yo yo, what is fine plus fife?"))
        assertEquals("3", SimpleArithmeticCommandRouter.answer("what is won plus too"))
        assertEquals("10", SimpleArithmeticCommandRouter.answer("what's five plus five"))
        assertEquals("10", SimpleArithmeticCommandRouter.answer("what he's five plus five"))
        assertEquals(
            "what is five plus five",
            SimpleArithmeticCommandRouter.normalizeRecognizedRequest("what he's five plus five"),
        )
        assertEquals(
            "what he's talking about",
            SimpleArithmeticCommandRouter.normalizeRecognizedRequest("what he's talking about"),
        )
        assertEquals("10", SimpleArithmeticCommandRouter.answer("Yo, yo, yo, what's 5 plus 5?"))
        assertEquals("10", SimpleArithmeticCommandRouter.answer("what 5 plus 5?"))
        assertEquals(
            "what is 5 plus 5?",
            SimpleArithmeticCommandRouter.normalizeRecognizedRequest("what 5 plus 5?"),
        )
        assertEquals("10", SimpleArithmeticCommandRouter.answer("what is 12 minus 2"))
        assertEquals("42", SimpleArithmeticCommandRouter.answer("6 times 7"))
        assertEquals("2.5", SimpleArithmeticCommandRouter.answer("5 divided by 2"))
    }

    @Test
    fun `states division by zero clearly`() {
        assertEquals("Division by zero is undefined.", SimpleArithmeticCommandRouter.answer("8 divided by 0"))
    }

    @Test
    fun `does not claim to solve non arithmetic requests`() {
        assertNull(SimpleArithmeticCommandRouter.answer("what is the meaning of life"))
        assertNull(SimpleArithmeticCommandRouter.answer("add this reminder to tomorrow"))
        assertNull(SimpleArithmeticCommandRouter.answer("please tell me about five plus five"))
    }
}

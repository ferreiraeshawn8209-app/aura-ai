package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MemoryCorrectionCommandTest {
    @Test
    fun recognisesAnExplicitCorrectionAfterNo() {
        assertEquals("I prefer tea", MemoryCorrectionCommand.extract("no, I prefer tea"))
        assertEquals("I prefer tea", MemoryCorrectionCommand.extract("No. Actually, I prefer tea"))
    }

    @Test
    fun recognisesActuallyAndWrongPhrasings() {
        assertEquals("my name is Shawn", MemoryCorrectionCommand.extract("Actually, my name is Shawn"))
        assertEquals("I live in Cape Town", MemoryCorrectionCommand.extract("That's wrong, I live in Cape Town"))
        assertEquals("I use Java", MemoryCorrectionCommand.extract("correction: I use Java"))
    }

    @Test
    fun anOrdinaryNoIsNotACorrection() {
        assertNull(MemoryCorrectionCommand.extract("no"))
        assertNull(MemoryCorrectionCommand.extract("No, thank you."))
        assertNull(MemoryCorrectionCommand.extract("No, thanks"))
        assertNull(MemoryCorrectionCommand.extract("no problem"))
    }

    @Test
    fun aQuestionIsNeverSavedAsACorrection() {
        assertNull(MemoryCorrectionCommand.extract("no, do I prefer tea?"))
    }

    @Test
    fun aCredentialIsNeverSavedAsACorrection() {
        assertNull(MemoryCorrectionCommand.extract("no, the password is hunter2"))
        assertNull(MemoryCorrectionCommand.extract("actually my api key is sk-abcdefghijklmnop"))
    }

    @Test
    fun anUnrelatedSentenceIsNotACorrection() {
        assertNull(MemoryCorrectionCommand.extract("what is the weather today"))
    }
}

package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZonedDateTime

class ClockCommandRouterTest {
    private val now = ZonedDateTime.parse("2026-10-16T13:05:00+02:00[Africa/Johannesburg]")

    @Test
    fun answersCommonTimeQuestionsFromTheDeviceClock() {
        val expected = "It's 1:05 PM SAST."

        assertEquals(expected, ClockCommandRouter.answer("Tell me the time", now))
        assertEquals(expected, ClockCommandRouter.answer("What's the time?", now))
        assertEquals(expected, ClockCommandRouter.answer("Yo, what's the current time?", now))
        assertEquals(expected, ClockCommandRouter.answer("what time is it now", now))
    }

    @Test
    fun answersDateQuestionsFromTheDeviceClock() {
        assertEquals("Today is Friday, 16 October 2026.", ClockCommandRouter.answer("What day is it?", now))
        assertEquals("Today is Friday, 16 October 2026.", ClockCommandRouter.answer("What's today's date", now))
    }

    @Test
    fun leavesGeneralOrAmbiguousQuestionsForTheAssistant() {
        assertNull(ClockCommandRouter.answer("What time should I leave for work?", now))
        assertNull(ClockCommandRouter.answer("How do I set an alarm for 7?", now))
    }
}

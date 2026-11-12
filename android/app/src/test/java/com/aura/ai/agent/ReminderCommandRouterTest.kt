package com.aura.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class ReminderCommandRouterTest {
    @Test
    fun routesReminderWithActivityAndConvertsMinutes() {
        val step = ReminderCommandRouter.route("Remind me in 10 minutes to call Shawn")

        assertNotNull(step)
        assertEquals("set_timer", step?.tool)
        assertEquals(mapOf("title" to "call Shawn", "seconds" to "600"), step?.args)
    }

    @Test
    fun routesTimerWithoutActivityAndUsesTimerTitle() {
        val step = ReminderCommandRouter.route("Set a timer for 5 mins")

        assertEquals(mapOf("title" to "Timer complete", "seconds" to "300"), step?.args)
    }

    @Test
    fun routesHoursAndPreservesReminderDescription() {
        val step = ReminderCommandRouter.route("Please remind me in 2 hours about the oven")

        assertEquals(mapOf("title" to "the oven", "seconds" to "7200"), step?.args)
    }

    @Test
    fun rejectsOutOfRangeAndOverflowDurations() {
        assertNull(ReminderCommandRouter.route("Remind me in 25 hours to call Shawn"))
        assertNull(ReminderCommandRouter.route("Remind me in 999999999999999999999999 minutes to call Shawn"))
        assertNull(ReminderCommandRouter.route("Remind me in 0 seconds to call Shawn"))
    }

    @Test
    fun leavesAmbiguousOrUnrelatedRequestsToThePlanner() {
        assertNull(ReminderCommandRouter.route("Remind me to call Shawn"))
        assertNull(ReminderCommandRouter.route("What is a good timer app?"))
    }
}

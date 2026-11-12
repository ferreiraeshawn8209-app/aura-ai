package com.aura.ai.agent.tool

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant
import java.time.format.DateTimeParseException

class ReminderArgumentsTest {
    @Test fun timerAcceptsBoundaries() {
        assertEquals(1, ReminderArguments.timerSeconds("1"))
        assertEquals(86400, ReminderArguments.timerSeconds("86400"))
    }

    @Test fun timerRejectsInvalidDurations() {
        listOf("0", "-1", "86401", "1.5", "ten", "2147483648").forEach { raw ->
            assertThrows(IllegalArgumentException::class.java) { ReminderArguments.timerSeconds(raw) }
        }
    }

    @Test fun calendarUsesExplicitSouthAfricanOffset() {
        val now = Instant.parse("2026-10-10T00:00:00Z").toEpochMilli()
        val range = ReminderArguments.eventRange(
            "2026-10-11T09:00:00+02:00", "2026-10-11T09:01:00+02:00", now,
        )
        assertEquals(Instant.parse("2026-10-11T07:00:00Z").toEpochMilli(), range.first)
        assertEquals(60000L, range.second - range.first)
    }

    @Test fun calendarRejectsPastAndReversedTimes() {
        val now = Instant.parse("2026-10-10T00:00:00Z").toEpochMilli()
        assertThrows(IllegalArgumentException::class.java) {
            ReminderArguments.eventRange("2026-10-09T09:00:00+02:00", "2026-10-09T09:01:00+02:00", now)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ReminderArguments.eventRange("2026-10-11T09:00:00+02:00", "2026-10-11T08:00:00+02:00", now)
        }
    }

    @Test fun calendarRejectsMissingTimezone() {
        assertThrows(DateTimeParseException::class.java) {
            ReminderArguments.eventRange("2026-10-11T09:00:00", "2026-10-11T09:01:00", 0)
        }
    }

    @Test fun titleRejectsEmptyAndOversizedValues() {
        assertThrows(IllegalArgumentException::class.java) { ReminderArguments.title("  ") }
        assertThrows(IllegalArgumentException::class.java) { ReminderArguments.title("a".repeat(201)) }
    }
}

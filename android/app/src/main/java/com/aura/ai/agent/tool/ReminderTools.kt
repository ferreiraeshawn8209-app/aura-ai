package com.aura.ai.agent.tool

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.OffsetDateTime
import javax.inject.Inject

/** Date/time validation shared by the tools and their regression tests. */
internal object ReminderArguments {
    fun timerSeconds(raw: String): Int {
        val seconds = raw.trim().toIntOrNull()
        require(seconds != null && seconds in 1..86400) {
            "Provide a timer duration from 1 to 86400 whole seconds."
        }
        return seconds
    }

    fun eventRange(start: String, end: String, nowMillis: Long): Pair<Long, Long> {
        val startMillis = OffsetDateTime.parse(start.trim()).toInstant().toEpochMilli()
        val endMillis = OffsetDateTime.parse(end.trim()).toInstant().toEpochMilli()
        require(startMillis > nowMillis) { "The reminder must start in the future." }
        require(endMillis > startMillis) { "The end must be after the start." }
        return startMillis to endMillis
    }

    fun title(raw: String): String = raw.trim().also {
        require(it.isNotEmpty() && it.length <= 200) { "Provide a title of 1 to 200 characters." }
    }
}

class SetTimerTool @Inject constructor(
    private val scheduler: ReminderScheduler,
) : Tool {
    override val name = "set_timer"
    override val description = "Schedule a local Aura notification after a relative delay, such as remind me in ten minutes. Explain that Android may delay delivery. Confirm notification permission and do not claim exact alarm timing."
    override val parameters = mapOf(
        "title" to "What the user wants to be reminded about",
        "seconds" to "Requested duration in whole seconds, from 1 to 86400",
    )

    override suspend fun execute(args: Map<String, String>): ToolResult = try {
        val title = ReminderArguments.title(args["title"].orEmpty())
        val seconds = ReminderArguments.timerSeconds(args["seconds"].orEmpty())
        scheduler.schedule(title, seconds)
        ToolResult(true, "Scheduled an Aura reminder for about $seconds seconds from now: $title. Android may delay delivery, and reminder notifications must stay enabled.")
    } catch (error: Exception) {
        ToolResult(false, "", error.message ?: "Could not schedule the Aura reminder.")
    }
}

class CreateCalendarReminderTool @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : Tool {
    override val name = "create_calendar_reminder"
    override val description = "Prepare a dated reminder/event in the user's Calendar app. The user must save it and review its notification setting there. This tool opens a draft and does not verify that an event or notification was saved. Resolve the requested date/time using current_datetime; ask when ambiguous."
    override val parameters = mapOf(
        "title" to "Reminder or event title",
        "start" to "ISO 8601 date/time with explicit UTC offset, e.g. 2026-10-11T09:00:00+02:00",
        "end" to "ISO 8601 end after start with explicit UTC offset; for a reminder use one minute after start",
        "description" to "Optional notes requested by the user",
    )

    override suspend fun execute(args: Map<String, String>): ToolResult = try {
        val title = ReminderArguments.title(args["title"].orEmpty())
        val (start, end) = ReminderArguments.eventRange(
            args["start"].orEmpty(), args["end"].orEmpty(), System.currentTimeMillis(),
        )
        val notes = args["description"].orEmpty()
        require(notes.length <= 10000) { "Reminder notes must be at most 10000 characters." }
        val intent = Intent(Intent.ACTION_INSERT)
            .setDataAndType(CalendarContract.Events.CONTENT_URI, "vnd.android.cursor.item/event")
            .putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.Events.DESCRIPTION, notes)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        ToolResult(true, "Opened a calendar draft for $title at ${args["start"]}. Save it and review its notification setting in Calendar. The reminder has not been verified as saved.")
    } catch (error: Exception) {
        ToolResult(false, "", error.message ?: "Could not open Calendar. Use a date/time with an explicit UTC offset.")
    }
}

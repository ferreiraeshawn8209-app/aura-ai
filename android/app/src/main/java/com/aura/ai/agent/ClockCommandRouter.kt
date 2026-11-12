package com.aura.ai.agent

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Handles simple clock questions locally so voice replies do not wait on an AI model. */
internal object ClockCommandRouter {
    private val localRequestPhrases = listOf(
        "what time is it",
        "what time is it now",
        "what is the time",
        "what is the current time",
        "what's the time",
        "what's the current time",
        "tell me the time",
        "tell me the current time",
        "current time",
        "time please",
        "what's today's date",
        "what is today's date",
        "what's the date",
        "what is the date",
        "what's the date today",
        "what is the date today",
        "what day is it",
        "what day is today",
        "today's date",
    )
    private val timeRequest = Regex(
        "^(?:(?:hey|yo)[, ]+)?(?:what time is it(?: now)?|what(?:'s| is) the (?:current )?time|tell me (?:the )?(?:current )?time|current time|time please)$",
        RegexOption.IGNORE_CASE,
    )
    private val dateRequest = Regex(
        "^(?:(?:hey|yo)[, ]+)?(?:what(?:'s| is) (?:today's date|the date(?: today)?)|what day is (?:it|today)|today's date)$",
        RegexOption.IGNORE_CASE,
    )
    private val timeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val dateFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)
    private val zoneFormatter = DateTimeFormatter.ofPattern("z", Locale.ENGLISH)

    fun answer(request: String, now: ZonedDateTime = ZonedDateTime.now()): String? {
        val normalized = normalize(request)

        return when {
            timeRequest.matches(normalized) -> "It's ${now.format(timeFormatter)} ${now.format(zoneFormatter)}."
            dateRequest.matches(normalized) -> "Today is ${now.format(dateFormatter)}."
            else -> null
        }
    }

    /** Keep partial clock/date requests on the immediate local route until they are complete. */
    fun isPotentialLocalRequestPrefix(request: String): Boolean {
        val candidate = normalize(request).split(' ').filter(String::isNotBlank)
        if (candidate.isEmpty()) return false
        return localRequestPhrases.any { phrase ->
            val words = normalize(phrase).split(' ').filter(String::isNotBlank)
            candidate.size <= words.size && words.take(candidate.size) == candidate
        }
    }

    private fun normalize(request: String): String = request.trim()
        .lowercase(Locale.ROOT)
        .replace('\u2019', '\'')
        .replace(Regex("[.!?,]+$"), "")
        .replace(Regex("\\s+"), " ")
}

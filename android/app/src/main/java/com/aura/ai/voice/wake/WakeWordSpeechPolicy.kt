package com.aura.ai.voice.wake

/** Keeps wake-acknowledgement audio on the existing recognizer until barge-in handling finishes. */
internal object WakeWordSpeechPolicy {
    fun mayHandOffCommandPartial(awaitingCommand: Boolean, wakeAcknowledgementActive: Boolean): Boolean =
        awaitingCommand && !wakeAcknowledgementActive

    /** Hand off after a useful multiword prefix, keeping Vosk's words for the stronger recognizer. */
    fun shouldHandOffCommandPartial(
        awaitingCommand: Boolean,
        wakeAcknowledgementActive: Boolean,
        commandPrefix: String,
        completeDeterministicCommand: Boolean = false,
    ): Boolean = mayHandOffCommandPartial(awaitingCommand, wakeAcknowledgementActive) &&
        !completeDeterministicCommand &&
        commandPrefix.trim().split(WORD_SEPARATOR).count(String::isNotBlank) >= MIN_COMMAND_WORDS_FOR_HANDOFF

    fun commandPrefixAfterAcknowledgementInterruption(partial: String): String {
        val command = WakePhraseMatcher.strip(partial).trim()
        return ACKNOWLEDGEMENT_PREFIX.replaceFirst(command, "")
            .trim()
            .take(MAX_COMMAND_PREFIX_CHARS)
    }

    /** Only pass a finalized acknowledgement-time transcript onward if it is not Aura's echo. */
    fun commandPrefixAfterAcknowledgementResult(transcript: String, likelySpeechEcho: Boolean): String? =
        if (likelySpeechEcho) null else commandPrefixAfterAcknowledgementInterruption(transcript)

    private const val MAX_COMMAND_PREFIX_CHARS = 700
    private const val MIN_COMMAND_WORDS_FOR_HANDOFF = 2
    private val WORD_SEPARATOR = Regex("[^\\p{L}\\p{N}]+")
    private val ACKNOWLEDGEMENT_PREFIX = Regex(
        "^i(?:['’]?m|\\s+am)\\s+listening\\b(?:[\\s,.;:!?-]+go\\s+ahead\\b)?[\\s,.;:!?-]*",
        RegexOption.IGNORE_CASE,
    )
}

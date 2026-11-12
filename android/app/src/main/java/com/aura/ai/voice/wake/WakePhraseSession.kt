package com.aura.ai.voice.wake

internal sealed interface WakePhraseResult {
    data class Command(val text: String) : WakePhraseResult
    data object AwaitingCommand : WakePhraseResult
    data object Sleeping : WakePhraseResult
    data object NoMatch : WakePhraseResult
}

/** Tracks quiet standby, wake phrase capture, and a multi-turn voice session. */
internal class WakePhraseSession {
    private var awaitingCommand = false
    private var conversationActive = false
    private var partialWakePhrase = ""
    private var partialWakePhraseAtMs = 0L
    private var partialCommandAfterWake = ""

    val isAwaitingCommand: Boolean get() = awaitingCommand
    val isConversationActive: Boolean get() = conversationActive

    fun onFinalResults(
        transcripts: List<String>,
        preferredCommandMatch: (String) -> Boolean = { false },
    ): WakePhraseResult {
        val candidates = transcripts.filter(String::isNotBlank)
        if (candidates.isEmpty()) return WakePhraseResult.NoMatch
        val quietStandby = !awaitingCommand && !conversationActive
        // Offline ASR alternatives can rank a wake phrase correctly but garble
        // the request. Prefer a candidate that matches a known deterministic
        // command, while still requiring the wake phrase in quiet standby.
        val preferred = candidates.firstOrNull { candidate ->
            val hasWakePhrase = WakePhraseMatcher.matches(candidate)
            if (quietStandby && !hasWakePhrase) {
                false
            } else {
                val command = if (hasWakePhrase) WakePhraseMatcher.strip(candidate) else candidate.trim()
                preferredCommandMatch(command)
            }
        }
        // In quiet standby, recognize the wake phrase from any Vosk final
        // alternative. The first-ranked transcript can omit an unfamiliar
        // name even when another acoustically plausible candidate captured it.
        val transcript = preferred ?: if (quietStandby) {
            candidates.firstOrNull(WakePhraseMatcher::matches) ?: candidates.first()
        } else {
            candidates.first()
        }
        val currentTranscript = transcript.trim()
        // Once a conversation is active, a standalone wake-word fragment is
        // ambient speech, not a user turn. Passing "yo" to the model causes a
        // generic reply that can then be interrupted by the actual request.
        if (conversationActive && !WakePhraseMatcher.matches(currentTranscript) &&
            WakePhraseMatcher.isPartial(currentTranscript)
        ) {
            return WakePhraseResult.NoMatch
        }
        val combinedTranscript = if (quietStandby) {
            val hasRecentPartial = partialWakePhrase.isNotBlank() &&
                System.currentTimeMillis() - partialWakePhraseAtMs <= PARTIAL_WAKE_PHRASE_WINDOW_MS
            listOfNotNull(partialWakePhrase.takeIf { hasRecentPartial }, currentTranscript)
                .joinToString(" ")
                .also { partialWakePhrase = "" }
        } else {
            currentTranscript
        }
        val wakePhraseHeard = WakePhraseMatcher.matches(combinedTranscript)
        if (quietStandby && !wakePhraseHeard) {
            if (WakePhraseMatcher.isPartial(combinedTranscript)) {
                partialWakePhrase = combinedTranscript
                partialWakePhraseAtMs = System.currentTimeMillis()
            }
            return WakePhraseResult.NoMatch
        }
        val recognizedCommand = if (wakePhraseHeard) WakePhraseMatcher.strip(combinedTranscript) else combinedTranscript
        val commandAfterWake = if (awaitingCommand) {
            mergeCommandPartial(partialCommandAfterWake, recognizedCommand)
                .also { partialCommandAfterWake = "" }
        } else {
            recognizedCommand
        }

        if ((awaitingCommand || conversationActive) && WakePhraseMatcher.isSleepCommand(commandAfterWake)) {
            reset()
            return WakePhraseResult.Sleeping
        }

        if (awaitingCommand) {
            awaitingCommand = false
            if (commandAfterWake.isBlank()) {
                awaitingCommand = true
                return WakePhraseResult.AwaitingCommand
            }
            conversationActive = true
            return WakePhraseResult.Command(commandAfterWake.take(MAX_COMMAND_LENGTH))
        }

        if (conversationActive) {
            if (WakePhraseMatcher.matches(transcript) && commandAfterWake.isBlank()) {
                awaitingCommand = true
                return WakePhraseResult.AwaitingCommand
            }
            return WakePhraseResult.Command(commandAfterWake.take(MAX_COMMAND_LENGTH))
        }

        if (!wakePhraseHeard) return WakePhraseResult.NoMatch
        if (commandAfterWake.isNotBlank()) {
            conversationActive = true
            return WakePhraseResult.Command(commandAfterWake.take(MAX_COMMAND_LENGTH))
        }
        awaitingCommand = true
        return WakePhraseResult.AwaitingCommand
    }

    /** Open the command window as soon as offline recognition hears the full wake phrase. */
    fun onPartialResults(transcript: String): Boolean {
        if (awaitingCommand) {
            rememberCommandPartial(transcript)
            return false
        }
        if (conversationActive || !WakePhraseMatcher.matches(transcript)) return false
        awaitingCommand = true
        rememberCommandPartial(transcript)
        partialWakePhrase = ""
        partialWakePhraseAtMs = 0L
        return true
    }

    /** Show only wake-like standby words; hide unrelated ambient speech. */
    fun shouldShowPartialPreview(transcript: String): Boolean =
        awaitingCommand || conversationActive || WakePhraseMatcher.isPartial(transcript)

    /** Preserve an active hands-free session across a recoverable recognizer restart. */
    fun onRecognitionError(): Boolean {
        val preserveSession = awaitingCommand || conversationActive
        if (!preserveSession) {
            partialWakePhrase = ""
            partialWakePhraseAtMs = 0L
            partialCommandAfterWake = ""
        }
        return preserveSession
    }

    fun reset() {
        awaitingCommand = false
        conversationActive = false
        partialWakePhrase = ""
        partialWakePhraseAtMs = 0L
        partialCommandAfterWake = ""
    }

    private fun rememberCommandPartial(transcript: String) {
        val candidate = if (WakePhraseMatcher.matches(transcript)) {
            WakePhraseMatcher.strip(transcript)
        } else {
            transcript.trim()
        }
        if (candidate.isNotBlank()) {
            partialCommandAfterWake = mergeCommandPartial(partialCommandAfterWake, candidate)
        }
    }

    private fun mergeCommandPartial(partial: String, recognized: String): String {
        val saved = partial.trim()
        val final = recognized.trim()
        if (saved.isBlank()) return final
        if (final.isBlank()) return saved

        val savedWords = saved.words()
        val finalWords = final.words()
        val finalIsTruncatedPrefix = finalWords.size < savedWords.size &&
            savedWords.take(finalWords.size) == finalWords
        return if (finalIsTruncatedPrefix) saved else final
    }

    private fun String.words(): List<String> = lowercase()
        .split(WORD_SEPARATOR)
        .filter(String::isNotBlank)

    private companion object {
        const val MAX_COMMAND_LENGTH = 700
        const val PARTIAL_WAKE_PHRASE_WINDOW_MS = 5_000L
        val WORD_SEPARATOR = Regex("[^\\p{L}\\p{N}]+")
    }
}

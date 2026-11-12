package com.aura.ai.voice.wake

/**
 * Confirms real user speech from consecutive Vosk partial results before pausing
 * Aura. Echoed TTS and common hesitation sounds never trigger a barge-in. An
 * interruption word cannot override a positive echo match because Aura itself
 * may be speaking the same word.
 */
internal class WakeWordBargeInPolicy {
    private var previousPartial = ""
    private var stablePartialCount = 0

    /** Listen for barge-in only during final answer playback or while confirming a paused answer. */
    fun canCaptureInterruption(
        finalReplyPlaybackActive: Boolean,
        responsePausedForBargeIn: Boolean,
    ): Boolean = finalReplyPlaybackActive || responsePausedForBargeIn

    @Synchronized
    fun shouldPauseFor(partial: String, likelySpeechEcho: Boolean): Boolean {
        val normalized = partial
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N} ]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

        if (likelySpeechEcho || normalized.isBlank() || normalized in FILLERS) {
            resetState()
            return false
        }
        if (normalized.length < 2) return false

        val continuesSameSpeech = previousPartial.isNotBlank() &&
            (normalized.startsWith(previousPartial) || previousPartial.startsWith(normalized))
        stablePartialCount = if (continuesSameSpeech) stablePartialCount + 1 else 1
        previousPartial = normalized

        if (stablePartialCount < 2) return false
        resetState()
        return true
    }

    /** A partial can look like user speech but resolve to TTS echo or noise at final ASR. */
    fun shouldResumeReplyAfterFinalResult(likelySpeechEcho: Boolean, matchedCommand: Boolean): Boolean =
        likelySpeechEcho || !matchedCommand

    /** Only resume after the wake-phrase session has confirmed that a final transcript is not a command. */
    fun shouldResumeReplyAfterFinalResult(result: WakePhraseResult, likelySpeechEcho: Boolean): Boolean =
        result == WakePhraseResult.NoMatch && shouldResumeReplyAfterFinalResult(
            likelySpeechEcho = likelySpeechEcho,
            matchedCommand = false,
        )

    /** A final echo after a partial paused playback must resume, not cancel, the current answer. */
    fun shouldResolvePausedBargeInAsEcho(
        commandActive: Boolean,
        responsePausedForBargeIn: Boolean,
        likelySpeechEcho: Boolean,
    ): Boolean = commandActive && responsePausedForBargeIn && likelySpeechEcho

    @Synchronized
    fun reset() = resetState()

    private fun resetState() {
        previousPartial = ""
        stablePartialCount = 0
    }

    private companion object {
        val FILLERS = setOf("uh", "um", "hmm", "mm")
    }
}

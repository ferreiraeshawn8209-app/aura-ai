package com.aura.ai.voice

/** Matches speech-recognition output against the text Aura is currently speaking. */
internal object SpeechEchoMatcher {
    fun isLikelyEcho(spokenText: String, transcript: String): Boolean {
        val spoken = spokenText.speechWords()
        val heard = transcript.speechWords()
        if (spoken.isEmpty() || heard.isEmpty()) return false
        if (heard.size == 1) return heard.single().length >= 2 && heard.single() in spoken

        if (spoken.joinToString(" ").contains(heard.joinToString(" "))) return true
        if (heard.size == 2) return longestCommonSubsequence(spoken, heard) == heard.size
        if (heard.size < MIN_FUZZY_WORDS) return false

        val longestRun = longestCommonRun(spoken, heard)
        val minimumMatches = heard.size - MAX_MISHEARD_WORDS
        return longestRun >= MIN_COMMON_RUN && longestCommonSubsequence(spoken, heard) >= minimumMatches
    }

    private fun longestCommonRun(spoken: List<String>, heard: List<String>): Int {
        var longest = 0
        for (spokenStart in spoken.indices) {
            for (heardStart in heard.indices) {
                var run = 0
                while (
                    spokenStart + run < spoken.size &&
                    heardStart + run < heard.size &&
                    spoken[spokenStart + run] == heard[heardStart + run]
                ) {
                    run++
                }
                longest = maxOf(longest, run)
            }
        }
        return longest
    }

    private fun longestCommonSubsequence(first: List<String>, second: List<String>): Int {
        val previous = IntArray(second.size + 1)
        val current = IntArray(second.size + 1)
        for (firstWord in first) {
            for (index in second.indices) {
                current[index + 1] = if (firstWord == second[index]) {
                    previous[index] + 1
                } else {
                    maxOf(previous[index + 1], current[index])
                }
            }
            current.copyInto(previous)
            current.fill(0)
        }
        return previous.last()
    }

    private fun String.speechWords(): List<String> = lowercase()
        // Vosk may transcribe the spoken contraction "I'm" as "im", "I am",
        // or a short prefix such as "im on". Canonicalize those forms before
        // comparing so Aura does not mistake its own acknowledgement for a
        // user interruption and cancel the answer that is still generating.
        .replace(Regex("\\bi\\s+am\\b"), "im")
        .replace(APOSTROPHES, "")
        .split(WORD_SEPARATOR)
        .filter(String::isNotBlank)

    private const val MIN_FUZZY_WORDS = 3
    private const val MIN_COMMON_RUN = 2
    private const val MAX_MISHEARD_WORDS = 1
    private val APOSTROPHES = Regex("['’]")
    private val WORD_SEPARATOR = Regex("[^\\p{L}\\p{N}]+")
}

/** Retains the last spoken segment briefly so delayed ASR results are still filtered. */
internal class RecentSpeechEchoReference(
    private val nowMs: () -> Long,
    private val retentionMs: Long = DEFAULT_RETENTION_MS,
) {
    private var lastSpeechText = ""
    private var lastStoppedAtMs = NO_STOPPED_SPEECH

    @Synchronized
    fun playbackStarted(text: String) {
        lastSpeechText = text
        lastStoppedAtMs = NO_STOPPED_SPEECH
    }

    @Synchronized
    fun playbackStopped(text: String) {
        if (text.isNotBlank()) lastSpeechText = text
        if (lastSpeechText.isNotBlank()) lastStoppedAtMs = nowMs()
    }

    @Synchronized
    fun forRecognition(activeSpeechText: String): String {
        if (activeSpeechText.isNotBlank()) return activeSpeechText
        val elapsed = nowMs() - lastStoppedAtMs
        return lastSpeechText.takeIf { lastStoppedAtMs != NO_STOPPED_SPEECH && elapsed in 0..retentionMs }.orEmpty()
    }

    private companion object {
        const val DEFAULT_RETENTION_MS = 3_000L
        const val NO_STOPPED_SPEECH = Long.MIN_VALUE
    }
}

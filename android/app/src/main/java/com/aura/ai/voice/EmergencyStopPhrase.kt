package com.aura.ai.voice

import java.util.Locale

/**
 * The owner-authorised emergency stop phrase, recognised by plain string work.
 *
 * This deliberately involves no model, no prompt and no settings read: Aura cannot
 * argue its way past it, because nothing in Aura's reasoning runs before it. The
 * match is the whole utterance after normalising case, punctuation and spacing, so
 * ordinary speech that merely contains "stop" can never trigger a shutdown.
 */
internal object EmergencyStopPhrase {
    const val PHRASE = "STOP KULTURE AURA"

    fun matches(transcript: String): Boolean = normalize(transcript) == NORMALIZED_PHRASE

    /**
     * The same phrase as a recogniser heard it.
     *
     * The bundled offline model has no "kulture" in its graph (verified: zero
     * occurrences of the word, while "culture" is present), so speech recognition
     * can only ever write the owner's coined word with a C. Both spellings are
     * accepted here and nothing else may differ: the whole utterance, no extra
     * words, no fragments. Typed text stays strict — [matches] — and the
     * accidental-activation rule ("stop culture aura" merely mentioned inside a
     * request must reach the model) still holds for a written sentence.
     */
    fun matchesSpoken(transcript: String): Boolean = normalize(transcript) in SPOKEN_PHRASES

    /** What Aura says once the latch is set, and what it says while one is still in force. */
    const val STOPPED_NOTICE =
        "Aura is stopped. The emergency stop is still engaged, so clear it in Settings before asking again."

    const val CONFIRMATION = "Stopped. Aura stays off until you clear the emergency stop in Settings."

    private fun normalize(text: String): String = text
        .uppercase(Locale.ROOT)
        .replace(NON_SPOKEN, " ")
        .trim()
        .replace(WHITESPACE, " ")

    // Declared before NORMALIZED_PHRASE: an object's properties initialise top to
    // bottom, so normalise() would read null regexes if these came later.
    private val NON_SPOKEN = Regex("[^\\p{L}\\p{N}]+")
    private val WHITESPACE = Regex("\\s+")
    private val NORMALIZED_PHRASE = normalize(PHRASE)
    private val SPOKEN_PHRASES = setOf(NORMALIZED_PHRASE, normalize("STOP CULTURE AURA"))
}

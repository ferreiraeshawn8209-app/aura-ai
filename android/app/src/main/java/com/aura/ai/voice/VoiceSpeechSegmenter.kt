package com.aura.ai.voice

/** Releases streamed text to speech in short, natural chunks while generation continues. */
internal object VoiceSpeechSegmenter {
    private const val MAX_SEGMENT_CHARS = 48
    private const val MIN_WORD_BREAK_CHARS = 24

    fun takeReadySegments(buffer: StringBuilder, flush: Boolean): List<String> {
        val segments = mutableListOf<String>()
        while (buffer.isNotEmpty()) {
            val text = buffer.toString()
            val sentenceEnd = text.indexOfFirst { it == '.' || it == '!' || it == '?' || it == '\n' }
            val commaEnd = text.indexOf(',', MIN_WORD_BREAK_CHARS)
            val boundary = when {
                sentenceEnd >= 0 && sentenceEnd < MAX_SEGMENT_CHARS -> sentenceEnd + 1
                commaEnd in MIN_WORD_BREAK_CHARS until MAX_SEGMENT_CHARS -> commaEnd + 1
                text.length >= MAX_SEGMENT_CHARS -> text.lastIndexOf(' ', MAX_SEGMENT_CHARS)
                    .takeIf { it >= MIN_WORD_BREAK_CHARS } ?: MAX_SEGMENT_CHARS
                flush -> text.length
                else -> break
            }
            val segment = text.substring(0, boundary).trim()
            buffer.delete(0, boundary)
            if (segment.isNotBlank()) segments += segment
        }
        return segments
    }
}

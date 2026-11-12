package com.aura.ai.voice

/** Makes the same answer comfortable to hear through phone TTS or a custom voice. */
internal object SpeechTextFormatter {
    private val fencedCode = Regex("(?s)```.*?```|~~~.*?~~~")
    private val markdownLink = Regex("""\[([^\]]+)]\((?:https?://)?[^)]+\)""", RegexOption.IGNORE_CASE)
    private val rawUrl = Regex("""https?://[^\s<>()]+""", RegexOption.IGNORE_CASE)

    fun clean(text: String): String {
        var includesCode = false
        var includesLink = false
        var result = fencedCode.replace(text) {
            includesCode = true
            " "
        }
        result = markdownLink.replace(result) {
            includesLink = true
            it.groupValues[1]
        }
        result = rawUrl.replace(result) { match ->
            includesLink = true
            val trailingPunctuation = match.value.takeLastWhile { it in ".,!?;:" }
            trailingPunctuation
        }
        result = Regex("(?m)^\\s{0,3}#{1,6}\\s*").replace(result, "")
        result = Regex("(?m)^\\s*(?:[-*+]|\\d+[.)])\\s+").replace(result, "")
        result = Regex("(?m)^\\s*>\\s?").replace(result, "")
        result = Regex("(?m)^\\s*\\|?\\s*[-:| ]{3,}\\|?\\s*$").replace(result, " ")
        result = result.replace('|', ' ')
        result = Regex("[`*_~]{1,3}").replace(result, "")
        result = Regex("\\s+([,.;!?])").replace(result, "$1")
        result = Regex("([.!?])(?:\\s*[.!?])+").replace(result, "$1")
        result = Regex("\\s+").replace(result, " ").trim()

        if (includesLink) result = listOf(result, "I've put the link in the chat.").filter(String::isNotBlank).joinToString(" ")
        if (includesCode) result = listOf(result, "I've put the code in the chat.").filter(String::isNotBlank).joinToString(" ")
        return result
    }
}

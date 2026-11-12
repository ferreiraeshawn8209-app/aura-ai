package com.aura.ai.agent

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** Answers short, unambiguous arithmetic locally so a spoken turn does not wait on a model. */
internal object SimpleArithmeticCommandRouter {
    private val expression = Regex(
        "^(?:(?:what(?:'s| is| he's)(?: the answer to)?|calculate|compute|solve)\\s+)?(.+?)\\s+(plus|add|\\+|minus|subtract|−|-|times|multiplied by|\\*|x|×|divided by|over|/|÷)\\s+(.+?)\\??$",
        RegexOption.IGNORE_CASE,
    )
    private val numberWords = mapOf(
        "zero" to 0L, "one" to 1L, "two" to 2L, "three" to 3L, "four" to 4L,
        "five" to 5L, "six" to 6L, "seven" to 7L, "eight" to 8L, "nine" to 9L,
        "ten" to 10L, "eleven" to 11L, "twelve" to 12L, "thirteen" to 13L,
        "fourteen" to 14L, "fifteen" to 15L, "sixteen" to 16L, "seventeen" to 17L,
        "eighteen" to 18L, "nineteen" to 19L, "twenty" to 20L,
    )
    /** Common speech-recognition homophones, used only after an arithmetic operator matched. */
    private val spokenNumberAliases = mapOf(
        "won" to 1L,
        "to" to 2L, "too" to 2L,
        "tree" to 3L,
        "for" to 4L,
        "fine" to 5L, "fife" to 5L,
        "sicks" to 6L,
        "ate" to 8L,
    )

    fun answer(request: String): String? = answerWithoutNormalization(normalizeRecognizedRequest(request))

    private fun answerWithoutNormalization(request: String): String? {
        val text = normalizeVoiceMathQuestion(request)
        val match = expression.matchEntire(text) ?: return null
        val left = parseNumber(match.groupValues[1]) ?: return null
        val right = parseNumber(match.groupValues[3]) ?: return null
        val operator = match.groupValues[2].lowercase(Locale.ROOT)
        val result = runCatching {
            when (operator) {
                "plus", "add", "+" -> left.add(right)
                "minus", "subtract", "−", "-" -> left.subtract(right)
                "times", "multiplied by", "*", "x", "×" -> left.multiply(right)
                "divided by", "over", "/", "÷" -> {
                    if (right.compareTo(BigDecimal.ZERO) == 0) return "Division by zero is undefined."
                    left.divide(right, 8, RoundingMode.HALF_UP).stripTrailingZeros()
                }
                else -> return null
            }
        }.getOrNull() ?: return null
        return result.stripTrailingZeros().toPlainString()
    }

    /** Remove only common conversational wrappers; the arithmetic itself must still parse exactly. */
    private fun normalizeVoiceMathQuestion(request: String): String {
        var text = request.trim()
            .lowercase(Locale.ROOT)
            .replace('\u2019', '\'')
            .replace(Regex("\\s+"), " ")
        text = text.replace(Regex("^(?:(?:yo|hey)[, ]+){1,3}"), "")
        text = text.removePrefix("please ")

        val conversationalPrefixes = listOf(
            "can you please tell me ",
            "could you please tell me ",
            "can you tell me ",
            "could you tell me ",
            "please tell me ",
            "tell me ",
            "can you please calculate ",
            "could you please calculate ",
            "can you calculate ",
            "could you calculate ",
        )
        conversationalPrefixes.firstOrNull(text::startsWith)?.let { prefix ->
            text = text.removePrefix(prefix)
        }

        return text
            .replace(Regex("[.!?,]+$"), "")
            .replace(Regex("[, ]+(?:please|now|for me|thanks?)$"), "")
            .replace(Regex("[.!?,]+$"), "")
            .trim()
    }

    /** Repairs a common English speech-recognition split only when it forms valid arithmetic. */
    fun normalizeRecognizedRequest(request: String): String {
        val candidate = request.replace(
            Regex("\\bwhat\\s+he's\\b", RegexOption.IGNORE_CASE),
            "what is",
        )
        if (answerWithoutNormalization(candidate) != null) return candidate

        // A mid-sentence recognizer handoff can keep "what" from Vosk but
        // miss the short copula "is" in Android's final transcript. Restore it
        // only when the resulting sentence is an unambiguous arithmetic request.
        val missingCopula = Regex("^what\\s+(.+)$", RegexOption.IGNORE_CASE)
            .matchEntire(candidate)
            ?.groupValues
            ?.get(1)
            ?.let { "what is $it" }
        return if (missingCopula != null && answerWithoutNormalization(missingCopula) != null) {
            missingCopula
        } else {
            request
        }
    }

    private fun parseNumber(raw: String): BigDecimal? {
        val normalized = raw.trim().removePrefix("(").removeSuffix(")")
        (numberWords[normalized] ?: spokenNumberAliases[normalized])?.let { return BigDecimal.valueOf(it) }
        if (!normalized.matches(Regex("[+-]?\\d{1,12}(?:\\.\\d{1,8})?"))) return null
        return normalized.toBigDecimalOrNull()
    }
}

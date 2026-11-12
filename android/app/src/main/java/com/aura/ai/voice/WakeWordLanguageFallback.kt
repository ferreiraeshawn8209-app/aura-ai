package com.aura.ai.voice

/** Tries a remembered working locale, then compatible device locales and the service default. */
internal class WakeWordLanguageFallback(
    deviceLanguageTag: String,
    preferredLanguageTag: String? = null,
    hasPreferredLanguage: Boolean = false,
) {
    private val candidates: List<String?> = buildList {
        val exact = deviceLanguageTag.trim().takeIf(String::isNotBlank)
        if (hasPreferredLanguage) add(preferredLanguageTag?.takeIf(String::isNotBlank))

        val preferredLanguageBase = preferredLanguageTag
            ?.substringBefore('-')
            ?.takeIf(String::isNotBlank)
        val exactLanguageBase = exact?.substringBefore('-')?.takeIf(String::isNotBlank)
        val rememberedLocaleWorksForThisLanguage = hasPreferredLanguage &&
            preferredLanguageTag != null &&
            preferredLanguageBase.equals(exactLanguageBase, ignoreCase = true)

        // Once a working English fallback is remembered, don't spend another
        // recognition turn retrying the known-unsupported regional English tag.
        if (!rememberedLocaleWorksForThisLanguage && exact != null) add(exact)
        val base = exact?.substringBefore('-')?.takeIf { it.isNotBlank() && it != exact }
        if (base != null) add(base)
        add(null)
    }.distinct()
    private var index = 0

    fun current(): String? = candidates.getOrNull(index)

    /** Moves to the next locale; false means the provider default was already tried. */
    fun advance(): Boolean {
        if (index >= candidates.lastIndex) return false
        index += 1
        return true
    }

}

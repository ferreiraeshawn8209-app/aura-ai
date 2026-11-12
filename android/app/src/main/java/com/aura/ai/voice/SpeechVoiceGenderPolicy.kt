package com.aura.ai.voice

/** Use provider metadata when present, then infer only from explicit voice-name hints. */
internal object SpeechVoiceGenderPolicy {
    private val maleNames = setOf("alex", "daniel", "david", "george", "guy", "james", "mark", "oliver", "ryan", "thomas")
    private val femaleNames = setOf("allison", "aria", "ava", "fiona", "jenny", "karen", "moira", "samantha", "susan", "victoria", "zira")
    private val genderFeatureKeys = setOf("gender", "voice_gender", "sex")

    fun classify(
        name: String,
        suppliedGender: String? = null,
        featureHints: Set<String> = emptySet(),
    ): String? {
        normalizeGender(suppliedGender)?.let { return it }
        featureHints.firstNotNullOfOrNull(::genderFromFeature)?.let { return it }
        val normalized = name.lowercase()
        return when {
            Regex("(?:^|[\\s_#-])(?:female|feminine|woman|women)(?:$|[\\s_#-])").containsMatchIn(normalized) ||
                femaleNames.any { Regex("(?:^|[^a-z])$it(?:$|[^a-z])").containsMatchIn(normalized) } -> "female"
            Regex("(?:^|[\\s_#-])(?:male|masculine|man|men)(?:$|[\\s_#-])").containsMatchIn(normalized) ||
                maleNames.any { Regex("(?:^|[^a-z])$it(?:$|[^a-z])").containsMatchIn(normalized) } -> "male"
            else -> null
        }
    }

    private fun genderFromFeature(feature: String): String? {
        val value = feature.trim()
        val separator = value.indexOfFirst { it == '=' || it == ':' }
        if (separator < 0) return normalizeGender(value)
        val key = value.substring(0, separator).trim().lowercase()
        if (key !in genderFeatureKeys) return null
        return normalizeGender(value.substring(separator + 1))
    }

    private fun normalizeGender(value: String?): String? = when (value?.trim()?.lowercase()) {
        "male", "masculine", "man" -> "male"
        "female", "feminine", "woman" -> "female"
        else -> null
    }

    fun label(name: String, featureHints: Set<String> = emptySet()): String = when (classify(name, featureHints = featureHints)) {
        "male" -> "Male voice"
        "female" -> "Female voice"
        else -> "Voice type unknown"
    }

    fun austrianDeepMaleOption(
        id: String,
        index: Int,
        styleLabel: String = AustrianVoiceDesignStyle.CINEMATIC.label,
    ): SpeechVoiceOption = SpeechVoiceOption(
        id = id,
        label = "Male voice · Austrian German · $styleLabel · Aura Austrian Male $index · ElevenLabs",
        requiresNetwork = true,
        gender = "male",
    )
}

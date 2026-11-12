package com.aura.ai.research

import java.net.URI
import java.util.Locale

/** Daily report on verifiable human aging research, not a claim that immortality is attainable. */
internal object DefaultLongevityResearchGoal {
    const val TOPIC =
        "Human longevity research: recent clinical results, trial progress, and evidence-based healthy aging"

    val allowedHosts = setOf(
        "pubmed.ncbi.nlm.nih.gov",
        "clinicaltrials.gov",
        "nia.nih.gov",
        "nih.gov",
        "who.int",
        "fda.gov",
        "cochranelibrary.com",
    )

    fun matches(topic: String): Boolean =
        topic.contains("longevity", ignoreCase = true) &&
            (topic.contains("human", ignoreCase = true) ||
                topic.contains("aging", ignoreCase = true) ||
                topic.contains("ageing", ignoreCase = true))

    fun allowsUrl(url: String): Boolean {
        val parsed = runCatching { URI(url) }.getOrNull() ?: return false
        val host = parsed.host?.lowercase(Locale.ROOT) ?: return false
        return parsed.scheme.equals("https", ignoreCase = true) &&
            allowedHosts.any { host == it || host.endsWith(".$it") }
    }

    fun displayTitle(topic: String): String? =
        "Daily longevity research".takeIf { matches(topic) }

    fun searchQuery(): String =
        "human longevity healthy aging latest clinical trial results NIH PubMed ClinicalTrials.gov"

    fun instructions(): String =
        """Prepare a dated, evidence-based update on human longevity and healthspan research using only the supplied pages. Prioritize completed human clinical results, systematic reviews, and public-health or trial-registry records. Clearly distinguish published human findings from ongoing or registered trials, observational studies, and animal or cell research; a registry entry is not proof that an intervention works. State what is genuinely new versus what remains unknown. Do not claim that immortality has been achieved or that any intervention guarantees a longer life. Do not give diagnosis, dosage, or personalized treatment advice. Include practical healthy-aging actions only when supported by supplied official public-health sources, and label them general information. If the fetched evidence does not support a clear update, say so rather than filling gaps with speculation."""
}

package com.aura.ai.data.repository

import com.aura.ai.data.local.entity.SkillEntity

/** Selects approved skills that share meaningful terms with the current task. */
object SkillRelevancePolicy {
    private val ignoredTerms = setOf(
        "a", "about", "after", "all", "also", "an", "and", "any", "are", "as", "at", "be", "because",
        "before", "but", "by", "can", "could", "do", "does", "for", "from", "get", "give", "help", "here",
        "how", "i", "if", "in", "into", "is", "it", "just", "me", "my", "of", "on", "or", "please", "to",
        "use", "with", "would", "you", "your",
    )
    private val nonPluralTerms = setOf("analysis", "business", "gps", "news", "status")

    fun rank(query: String, skills: List<SkillEntity>): List<SkillEntity> {
        val queryTerms = terms(query)
        if (queryTerms.isEmpty()) return emptyList()

        val minimumMatches = if (queryTerms.size == 1) 1 else 2
        return skills.asSequence()
            .filter { it.status in ACTIVE_STATUSES }
            .mapNotNull { skill ->
                val titleTerms = terms(skill.name)
                val descriptionTerms = terms(skill.description)
                val titleMatches = queryTerms.intersect(titleTerms)
                val descriptionMatches = queryTerms.intersect(descriptionTerms)
                val matches = titleMatches + descriptionMatches
                if (matches.size < minimumMatches ||
                    (titleMatches.isEmpty() && descriptionMatches.size < minimumMatches)
                ) return@mapNotNull null

                RankedSkill(
                    skill = skill,
                    titleMatches = titleMatches.size,
                    totalMatches = matches.size,
                    queryCoverage = matches.size.toFloat() / queryTerms.size,
                )
            }
            .sortedWith(
                compareByDescending<RankedSkill> { it.titleMatches }
                    .thenByDescending { it.totalMatches }
                    .thenByDescending { it.queryCoverage }
                    .thenByDescending { it.skill.successRate }
                    .thenByDescending { it.skill.updatedTimestamp },
            )
            .map { it.skill }
            .toList()
    }

    private fun terms(text: String): Set<String> = Regex("[\\p{L}\\p{N}]+")
        .findAll(text.lowercase())
        .map { normalizeTerm(it.value) }
        .filter { it.length >= 2 && it !in ignoredTerms }
        .toSet()

    private fun normalizeTerm(term: String): String = when {
        term.length > 4 && term.endsWith("ies") -> term.dropLast(3) + "y"
        term.length > 3 && term.endsWith("s") && term !in nonPluralTerms && !term.endsWith("ss") -> term.dropLast(1)
        else -> term
    }

    private data class RankedSkill(
        val skill: SkillEntity,
        val titleMatches: Int,
        val totalMatches: Int,
        val queryCoverage: Float,
    )

    private val ACTIVE_STATUSES = setOf("VERIFIED", "STORE", "USE")
}

package com.aura.ai.research

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultLongevityResearchGoalTest {
    @Test
    fun defaultGoalIsConciseAndRecognizedForExistingGoalDetection() {
        assertTrue(DefaultLongevityResearchGoal.TOPIC.length <= 160)
        assertTrue(DefaultLongevityResearchGoal.matches(DefaultLongevityResearchGoal.TOPIC))
        assertTrue(DefaultLongevityResearchGoal.matches("Human longevity research update"))
        assertFalse(DefaultLongevityResearchGoal.matches("Android speech recognition"))
        assertTrue(DefaultLongevityResearchGoal.displayTitle(DefaultLongevityResearchGoal.TOPIC) == "Daily longevity research")
    }

    @Test
    fun redirectedPagesMustStayOnTheConfiguredEvidenceHosts() {
        assertTrue(DefaultLongevityResearchGoal.allowsUrl("https://pubmed.ncbi.nlm.nih.gov/123456"))
        assertTrue(DefaultLongevityResearchGoal.allowsUrl("https://www.nia.nih.gov/health/healthy-aging"))
        assertFalse(DefaultLongevityResearchGoal.allowsUrl("https://pubmed.ncbi.nlm.nih.gov.attacker.example/article"))
        assertFalse(DefaultLongevityResearchGoal.allowsUrl("http://clinicaltrials.gov/study/NCT00000001"))
        assertFalse(DefaultLongevityResearchGoal.allowsUrl("https://supplement.example/longevity"))
    }

    @Test
    fun updateUsesHumanEvidenceAndRejectsImmortalityOrPersonalTreatmentClaims() {
        val instructions = DefaultLongevityResearchGoal.instructions()

        assertTrue(instructions.contains("completed human clinical results"))
        assertTrue(instructions.contains("a registry entry is not proof"))
        assertTrue(instructions.contains("Do not claim that immortality has been achieved"))
        assertTrue(instructions.contains("Do not give diagnosis, dosage, or personalized treatment advice"))
        assertTrue(DefaultLongevityResearchGoal.searchQuery().contains("ClinicalTrials.gov"))
    }
}

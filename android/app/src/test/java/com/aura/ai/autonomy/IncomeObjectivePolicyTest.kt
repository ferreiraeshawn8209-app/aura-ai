package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.ObjectiveCategory
import com.aura.ai.data.local.entity.ObjectivePriority
import com.aura.ai.finance.income.IncomeVerdict
import com.aura.ai.finance.income.RiskSeverity
import com.aura.ai.finance.income.SurplusIncomeForm
import com.aura.ai.finance.income.SurplusIncomeIntake
import com.aura.ai.finance.income.SurplusIncomeReview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Integration-level unit tests: they run the real intake and the real IncomeOpportunityPolicy,
 * so the objective gate is exercised against actual verdicts rather than hand-built fakes.
 */
class IncomeObjectivePolicyTest {
    private fun form(
        name: String = "Weekend bike repair quotes",
        lawfulRequirements: String = "Register as a sole trader.\nDeclare the income.",
        startupCosts: String = "800",
        ongoingMonthlyCosts: String = "150",
        risks: String = "Demand may be seasonal",
        riskSeverity: RiskSeverity = RiskSeverity.MEDIUM,
        demandValidation: String = "Two shops asked for written quotes",
        demandVerified: Boolean = true,
        marketResearch: String = "Local shops charge R450 per service",
        marketResearchVerified: Boolean = true,
        approvedBudget: String = "2000",
    ) = SurplusIncomeForm(
        name = name,
        lawfulRequirements = lawfulRequirements,
        startupCosts = startupCosts,
        ongoingMonthlyCosts = ongoingMonthlyCosts,
        risks = risks,
        riskSeverity = riskSeverity,
        demandValidation = demandValidation,
        demandVerified = demandVerified,
        marketResearch = marketResearch,
        marketResearchVerified = marketResearchVerified,
        approvedBudget = approvedBudget,
    )

    private fun review(form: SurplusIncomeForm): SurplusIncomeReview =
        SurplusIncomeIntake.review(form).getOrThrow()

    private fun seed(form: SurplusIncomeForm): MasterMissionPolicy.Seed? =
        IncomeObjectivePolicy.objectiveFor(form, review(form))

    @Test
    fun a_worth_testing_idea_becomes_one_income_objective_that_needs_approval() {
        val seed = requireNotNull(seed(form()))

        assertEquals(ObjectiveCategory.INCOME, seed.category)
        assertEquals(ObjectivePriority.HIGH, seed.priority)
        assertTrue(seed.requiresApproval)
        assertTrue(seed.key.startsWith("income-idea:"))
        assertTrue(seed.title.contains("Weekend bike repair quotes"))
        assertTrue(seed.title.contains("950.00 ZAR"))
        assertTrue(seed.title.contains("2000"))
        assertTrue(seed.title.contains("Owner approval required before any spend"))
        assertTrue(seed.title.length <= 240)
        assertFalse(seed.title.contains("guaranteed", ignoreCase = true))
        assertFalse(seed.title.contains("risk-free", ignoreCase = true))
    }

    @Test
    fun every_other_verdict_is_refused() {
        val blocked = review(form(name = "Guaranteed returns club"))
        assertEquals(IncomeVerdict.BLOCKED, blocked.assessment.verdict)
        assertNull(IncomeObjectivePolicy.objectiveFor(form(name = "Guaranteed returns club"), blocked))

        val noBudget = review(form(approvedBudget = ""))
        assertEquals(IncomeVerdict.NEEDS_BUDGET, noBudget.assessment.verdict)
        assertNull(IncomeObjectivePolicy.objectiveFor(form(approvedBudget = ""), noBudget))

        val noEvidence = review(form(demandVerified = false))
        assertEquals(IncomeVerdict.INSUFFICIENT_EVIDENCE, noEvidence.assessment.verdict)
        assertNull(IncomeObjectivePolicy.objectiveFor(form(demandVerified = false), noEvidence))

        val highRisk = review(form(riskSeverity = RiskSeverity.HIGH))
        assertEquals(IncomeVerdict.HIGH_RISK, highRisk.assessment.verdict)
        assertNull(IncomeObjectivePolicy.objectiveFor(form(riskSeverity = RiskSeverity.HIGH), highRisk))
    }

    @Test
    fun the_same_idea_always_produces_the_same_key() {
        val first = requireNotNull(seed(form(name = "  Weekend BIKE repair  ")))
        val second = requireNotNull(seed(form(name = "weekend bike repair")))

        assertEquals(first.key, second.key)
        assertEquals(IncomeObjectivePolicy.keyFor("Weekend BIKE repair"), first.key)
    }

    @Test
    fun different_ideas_get_different_keys() {
        val first = requireNotNull(seed(form(name = "Weekend bike repair")))
        val second = requireNotNull(seed(form(name = "Weekend bike rentals")))

        assertNotEquals(first.key, second.key)
    }

    @Test
    fun a_name_with_no_usable_key_characters_is_refused() {
        assertNull(IncomeObjectivePolicy.keyFor("   "))
        assertNull(IncomeObjectivePolicy.keyFor("!!! ???"))
    }

    @Test
    fun a_long_name_and_budget_still_leave_a_bounded_title_with_the_approval_clause() {
        val seed = requireNotNull(
            seed(form(name = "B".repeat(120), approvedBudget = "9".repeat(60))),
        )

        assertTrue(seed.title.length <= 240)
        assertTrue(seed.title.contains("Owner approval required before any spend"))
    }
}

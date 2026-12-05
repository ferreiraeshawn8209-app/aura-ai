package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.ObjectiveCategory
import com.aura.ai.data.local.entity.ObjectivePriority
import com.aura.ai.finance.income.IncomeVerdict
import com.aura.ai.finance.income.SurplusIncomeForm
import com.aura.ai.finance.income.SurplusIncomeReview
import java.util.Locale

/**
 * Turns one assessed income idea into a single bounded mission objective.
 *
 * This is the only bridge between the Phase 6 evaluator and the existing mission system, and it is
 * deliberately narrow:
 *
 * - it refuses anything that is not a [IncomeVerdict.WORTH_TESTING] assessment, so a blocked,
 *   unbudgeted, unevidenced or high-risk idea can never become mission work;
 * - it emits the same [MasterMissionPolicy.Seed] the planner already uses, so the objective is
 *   stored by `AutonomousMissionRepository` in the existing table with no schema change;
 * - the seed always requires owner approval, and approving an INCOME objective only marks it
 *   active — no code path here spends, transfers, purchases or trades anything;
 * - the key is derived from the idea name, so promoting the same idea twice cannot duplicate it.
 */
internal object IncomeObjectivePolicy {
    private const val KEY_PREFIX = "income-idea:"
    private const val MAX_TITLE = 240
    private const val MAX_NAME = 60
    private const val MAX_BUDGET = 24
    private val SLUG_SEPARATORS = Regex("[^a-z0-9]+")

    /**
     * Returns the objective to queue, or null when this assessment must not become mission work.
     * Pure: no storage, clock, network, randomness or model call.
     */
    fun objectiveFor(form: SurplusIncomeForm, review: SurplusIncomeReview): MasterMissionPolicy.Seed? {
        if (review.assessment.verdict != IncomeVerdict.WORTH_TESTING) return null
        val name = form.name.trim()
        if (name.isEmpty()) return null
        val key = keyFor(name) ?: return null
        val currency = review.figures.currency
        val cashCost = review.assessment.oneOffCost + review.assessment.recurringCost
        val statedBudget = form.approvedBudget.trim().ifEmpty { "not stated" }.take(MAX_BUDGET)
        val title = "Prepare the bounded test of \"${name.take(MAX_NAME)}\" — stated cash cost " +
            "${money(cashCost, currency)}, stated budget \"$statedBudget\", " +
            "${review.assessment.verifiedEvidence} verified evidence item(s). " +
            "Owner approval required before any spend."
        return MasterMissionPolicy.Seed(
            key = key,
            title = title.take(MAX_TITLE),
            category = ObjectiveCategory.INCOME,
            priority = ObjectivePriority.HIGH,
            // Forced true regardless of caller: an income objective may lead to spending money.
            requiresApproval = true,
        )
    }

    /** Stable, bounded key so re-promoting the same idea is recognised instead of duplicated. */
    fun keyFor(name: String): String? {
        val slug = name.lowercase(Locale.ROOT)
            .replace(SLUG_SEPARATORS, "-")
            .trim('-')
            .take(140)
        return if (slug.isEmpty()) null else "$KEY_PREFIX$slug"
    }

    private fun money(amount: Double, currency: String): String =
        String.format(Locale.ROOT, "%.2f %s", amount, currency)
}

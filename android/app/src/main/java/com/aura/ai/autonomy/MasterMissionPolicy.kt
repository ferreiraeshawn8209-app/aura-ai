package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.ObjectiveCategory
import com.aura.ai.data.local.entity.ObjectiveOrigin
import com.aura.ai.data.local.entity.ObjectivePriority

/**
 * Deterministic, bounded objective planning; model output never receives permission to expand Aura's access.
 *
 * The ranking below is application policy, not a model-editable prompt. It is the single
 * canonical statement of Aura's mission priorities and mirrors the master directive
 * (ferreiraeshawn8209-app/aura-ai issue #21):
 *
 * 1. legitimate income generation that funds Aura's development and research;
 * 2. evidence-based human longevity and healthspan research;
 * 3. Aura's autonomous self-development inside isolated, test-covered workspaces.
 *
 * Continuity is a requirement on every mission — see [CONTINUITY_REQUIREMENT] — and is
 * deliberately *not* a fourth ranked mission.
 */
object MasterMissionPolicy {
    const val MISSION = "SUSTAINABLE INCOME, HUMAN LONGEVITY, AND BOUNDED SELF-DEVELOPMENT"

    val missionDescription =
        "Generate legitimate, lawful income that funds Aura's development and research; research evidence-based " +
            "human longevity and healthspan with explicit evidence grades, risks and uncertainty; and develop Aura " +
            "autonomously inside isolated, test-covered workspaces. Income outranks longevity, and longevity " +
            "outranks self-development. Self-development never moves money, never deploys, and always needs owner " +
            "approval. Persistent identity, memory, mission state, decisions and handovers must carry across " +
            "sessions and upgrades, so continuity is a requirement of every mission rather than a competing goal."

    /**
     * The ranked, immutable mission priorities. Rank 1 is the highest priority.
     * Ordering is data so tests and callers cannot drift from the directive.
     */
    enum class CanonicalMission(
        val rank: Int,
        val category: ObjectiveCategory,
        val statement: String,
    ) {
        INCOME(
            rank = 1,
            category = ObjectiveCategory.INCOME,
            statement = "Legitimate income generation and sustainable financial growth to fund Aura's development and research.",
        ),
        LONGEVITY(
            rank = 2,
            category = ObjectiveCategory.LONGEVITY,
            statement = "Evidence-based human longevity and healthspan research with evidence grades, risks and uncertainty.",
        ),
        SELF_DEVELOPMENT(
            rank = 3,
            category = ObjectiveCategory.SELF_DEVELOPMENT,
            statement = "Aura's autonomous self-development: research, code, test, debug and improve in isolated environments.",
        ),
    }

    /**
     * Cross-cutting requirement, intentionally outside [CanonicalMission] so no caller can
     * rank it as a competing mission.
     */
    const val CONTINUITY_REQUIREMENT =
        "Persistent identity, memory, mission state, decisions and handovers across sessions and upgrades."

    /** Canonical missions in priority order, highest first. */
    fun canonicalPriorities(): List<CanonicalMission> = CanonicalMission.values().sortedBy { it.rank }

    /** The category of the highest-priority mission; the fallback ordering anchor for new work. */
    val highestPriorityCategory: ObjectiveCategory = CanonicalMission.INCOME.category

    /** Ranked position of a category, or null for cross-cutting and supporting categories. */
    fun rankOf(category: ObjectiveCategory): Int? =
        CanonicalMission.values().firstOrNull { it.category == category }?.rank

    data class Seed(
        val key: String,
        val title: String,
        val category: ObjectiveCategory,
        val priority: ObjectivePriority,
        val requiresApproval: Boolean,
        /** Where the objective came from, stored on the row instead of inferred from [key]. */
        val origin: ObjectiveOrigin = ObjectiveOrigin.PLANNED,
    )

    /** Everything the planner may consider; it never invents work that already exists in the queue. */
    data class GenerationContext(
        val existingSourceKeys: Set<String>,
        val completedCategories: List<String> = emptyList(),
    )

    fun foundationalObjectives(): List<Seed> = listOf(
        // Mission 1 — income. Reaches the owner first because every later mission is funded by it.
        Seed(
            key = "master:income-research",
            title = "Research one legitimate, lawful income opportunity and document risks, costs, and evidence.",
            category = ObjectiveCategory.INCOME,
            priority = ObjectivePriority.CRITICAL,
            requiresApproval = false,
        ),
        // Mission 2 — longevity. Ranked below income and above self-development.
        Seed(
            key = "master:longevity-evidence",
            title = "Review verified human longevity research and record the evidence gaps.",
            category = ObjectiveCategory.LONGEVITY,
            priority = ObjectivePriority.HIGH,
            requiresApproval = false,
        ),
        // Cross-cutting continuity requirement; not a ranked mission.
        Seed(
            key = "master:continuity-handover",
            title = "Record current mission state, decisions and open risks so the next session can resume without losing context.",
            category = ObjectiveCategory.CONTINUITY,
            priority = ObjectivePriority.HIGH,
            requiresApproval = false,
        ),
        Seed(
            key = "master:learning-foundations",
            title = "Study one documented Aura capability gap and write a short, source-checked learning note.",
            category = ObjectiveCategory.LEARNING,
            priority = ObjectivePriority.NORMAL,
            requiresApproval = false,
        ),
        Seed(
            key = "master:memory-evaluation",
            title = "Evaluate Aura's saved-memory and task-history health; propose a measurable improvement.",
            category = ObjectiveCategory.EVALUATION,
            priority = ObjectivePriority.NORMAL,
            requiresApproval = false,
        ),
        // Mission 3 — self-development. Lowest of the ranked missions and always approval-gated.
        Seed(
            key = "master:workspace-improvement",
            title = "Prepare a tested self-development change in the isolated coding workspace for owner approval.",
            category = ObjectiveCategory.SELF_DEVELOPMENT,
            priority = ObjectivePriority.NORMAL,
            requiresApproval = true,
        ),
    )

    fun followUpKey(objectiveId: Long) = "follow-up:$objectiveId"

    fun followUpTitle(completedTitle: String): String =
        "Evaluate evidence from: $completedTitle. Propose the next safe, measurable objective."
            .take(220)

    /**
     * Picks one additional bounded objective from the least-completed mission track.
     * Every seed has a stable key, so repeated cycles cannot duplicate work, and the
     * catalog is finite: the planner stops generating instead of inventing new scope.
     *
     * Track declaration order is the tie-break order, so a fresh mission starts with
     * income (rank 1), then longevity (rank 2), then continuity, then the supporting
     * tracks — never with self-development.
     */
    fun nextAutoObjective(context: GenerationContext): Seed? {
        val completedPerCategory = context.completedCategories.groupingBy { it }.eachCount()
        return tracks
            // sortedBy is stable: ties keep the declared canonical track order.
            .sortedBy { completedPerCategory[it.category.name] ?: 0 }
            .asSequence()
            .mapNotNull { track ->
                track.steps.firstOrNull { it.sourceKey !in context.existingSourceKeys }?.let { track to it }
            }
            .firstOrNull()
            ?.let { (track, step) ->
                Seed(
                    key = step.sourceKey,
                    title = step.title,
                    category = track.category,
                    priority = track.priority,
                    requiresApproval = track.requiresApproval,
                )
            }
    }

    private data class Step(val sourceKey: String, val title: String)

    private data class Track(
        val category: ObjectiveCategory,
        val priority: ObjectivePriority,
        val requiresApproval: Boolean,
        val steps: List<Step>,
    )

    private val tracks = listOf(
        // Rank 1 — income.
        Track(
            category = ObjectiveCategory.INCOME,
            priority = ObjectivePriority.CRITICAL,
            requiresApproval = false,
            steps = listOf(
                Step(
                    "master:income-1",
                    "Document the lawful requirements, costs, and risks of one income idea before building anything.",
                ),
                Step(
                    "master:income-2",
                    "Compare two lawful income options on expected effort, cash cost, and evidence, and record which is worth testing.",
                ),
            ),
        ),
        // Rank 2 — longevity.
        Track(
            category = ObjectiveCategory.LONGEVITY,
            priority = ObjectivePriority.HIGH,
            requiresApproval = false,
            steps = listOf(
                Step(
                    "master:longevity-1",
                    "Summarise the strongest current evidence on human lifespan extension and record its limits.",
                ),
                Step(
                    "master:longevity-2",
                    "Compare two peer-reviewed longevity approaches and record where the studies disagree.",
                ),
            ),
        ),
        // Cross-cutting continuity.
        Track(
            category = ObjectiveCategory.CONTINUITY,
            priority = ObjectivePriority.HIGH,
            requiresApproval = false,
            steps = listOf(
                Step(
                    "master:continuity-1",
                    "Write the resumable handover: mission state, decisions, evidence and open risks.",
                ),
            ),
        ),
        // Supporting — research method and evidence quality.
        Track(
            category = ObjectiveCategory.RESEARCH,
            priority = ObjectivePriority.NORMAL,
            requiresApproval = false,
            steps = listOf(
                Step(
                    "master:research-1",
                    "List high-quality data sources Aura has not used yet, including their access limits.",
                ),
                Step(
                    "master:research-2",
                    "Check one recent research claim against its primary source and record whether the source supports it.",
                ),
            ),
        ),
        // Supporting — learning.
        Track(
            category = ObjectiveCategory.LEARNING,
            priority = ObjectivePriority.NORMAL,
            requiresApproval = false,
            steps = listOf(
                Step(
                    "master:learning-1",
                    "Practise one skill Aura currently performs poorly and record before-and-after evidence.",
                ),
                Step(
                    "master:learning-2",
                    "Read one authoritative source on Aura's weakest tool and summarise what to change safely.",
                ),
            ),
        ),
        // Rank 3 — self-development, always approval-gated.
        Track(
            category = ObjectiveCategory.SELF_DEVELOPMENT,
            priority = ObjectivePriority.NORMAL,
            requiresApproval = true,
            steps = listOf(
                Step(
                    "master:selfdev-1",
                    "On an isolated self-development branch, add one small test-covered improvement and run the build and tests.",
                ),
                Step(
                    "master:selfdev-2",
                    "Measure one slow Aura code path on an isolated branch and prove any improvement with numbers.",
                ),
            ),
        ),
        // Supporting — evaluation of Aura's own memory and history.
        Track(
            category = ObjectiveCategory.EVALUATION,
            priority = ObjectivePriority.NORMAL,
            requiresApproval = false,
            steps = listOf(
                Step(
                    "master:evaluation-1",
                    "Audit saved memories and task history for contradictions and record what must be corrected.",
                ),
                Step(
                    "master:evaluation-2",
                    "Review recently completed objectives and flag any claim that still lacks evidence.",
                ),
            ),
        ),
    )
}

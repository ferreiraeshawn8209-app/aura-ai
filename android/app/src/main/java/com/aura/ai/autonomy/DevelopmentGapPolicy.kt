package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.ObjectiveCategory
import com.aura.ai.data.local.entity.ObjectiveOrigin
import com.aura.ai.data.local.entity.ObjectivePriority

/**
 * Turns concrete, observed repository evidence into bounded development work.
 *
 * Aura may only propose a task from a signal it actually saw: a failing build, a failing
 * test run, a repository with no test workflow, or an explicitly inspected file. The policy
 * never invents a gap from a model's opinion, and every resulting seed is approval-gated and
 * has a stable source key, so re-observing the same gap cannot duplicate work.
 */
object DevelopmentGapPolicy {
    enum class SignalKind {
        BUILD_FAILED,
        TESTS_FAILED,
        NO_TESTS,
        UNVERIFIED_CANDIDATE,
        UNTESTED_CHANGE,
        OPEN_MARKER,
    }

    data class Signal(
        val kind: SignalKind,
        val detail: String,
        val path: String? = null,
    )

    data class Gap(
        val sourceKey: String,
        val title: String,
        val priority: ObjectivePriority,
        val detail: String,
        /** The kind of observation this gap came from, kept so a proposal can plan it. */
        val kind: SignalKind,
        /** Files the observation actually named; empty when it named none. */
        val files: List<String> = emptyList(),
    ) {
        fun toSeed(): MasterMissionPolicy.Seed = MasterMissionPolicy.Seed(
            key = sourceKey,
            title = title,
            category = ObjectiveCategory.SELF_DEVELOPMENT,
            priority = priority,
            // Code-producing work is always owner-gated, whatever the severity.
            requiresApproval = true,
            // Stored on the objective, so the loop guard never has to parse the key.
            origin = ObjectiveOrigin.GAP,
        )
    }

    fun identify(signals: List<Signal>): List<Gap> = signals
        .filter { it.detail.isNotBlank() }
        .groupBy { it.kind to it.path }
        .map { (key, group) ->
            val (kind, path) = key
            val detail = group.first().detail.trim()
            val label = path?.takeIf(String::isNotBlank)
            Gap(
                sourceKey = "gap:${kind.name.lowercase()}:" + (label ?: "repository"),
                title = titleFor(kind, label, detail),
                priority = priorityFor(kind),
                detail = detail.take(400),
                kind = kind,
                files = listOfNotNull(label?.takeIf(String::isNotBlank)),
            )
        }
        .sortedWith(compareByDescending<Gap> { it.priority.ordinal }.thenBy { it.sourceKey })

    private fun titleFor(kind: SignalKind, path: String?, detail: String): String {
        val location = path?.let { " in $it" } ?: ""
        val summary = detail.lineSequence().firstOrNull()?.take(120).orEmpty()
        return when (kind) {
            SignalKind.BUILD_FAILED -> "Fix the failing build$location, verify the candidate commit, and record evidence."
            SignalKind.TESTS_FAILED -> "Fix the failing tests$location on an isolated branch and prove the result."
            SignalKind.NO_TESTS -> "Add a smallest useful automated test$location and prove it runs."
            SignalKind.UNVERIFIED_CANDIDATE -> "Make the candidate branch verifiable: add the missing workflow or evidence$location."
            SignalKind.UNTESTED_CHANGE -> "Add coverage for the changed code$location and record before/after results."
            SignalKind.OPEN_MARKER -> "Resolve the recorded gap$location: $summary"
        }.take(220)
    }

    private fun priorityFor(kind: SignalKind): ObjectivePriority = when (kind) {
        SignalKind.BUILD_FAILED, SignalKind.TESTS_FAILED -> ObjectivePriority.HIGH
        SignalKind.NO_TESTS, SignalKind.UNVERIFIED_CANDIDATE -> ObjectivePriority.NORMAL
        SignalKind.UNTESTED_CHANGE, SignalKind.OPEN_MARKER -> ObjectivePriority.LOW
    }
}

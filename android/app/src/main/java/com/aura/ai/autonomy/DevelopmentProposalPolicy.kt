package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.ObjectiveOrigin

/**
 * Turns one observed development gap into a bounded implementation proposal: the files a step
 * may read, the ordered steps, and the evidence that would prove the change.
 *
 * This is the plan stage between observing a gap and verifying a change. Until now a gap became
 * only a title ([DevelopmentGapPolicy.Gap.toSeed]), so the observation that produced it was
 * reduced to a one-line heading and the owner had nothing actionable to approve. The proposal
 * keeps that detail and adds only steps the existing pipeline can actually check: a real read, the
 * same build or test stage Aura already runs, and a recorded result for the pinned commit.
 *
 * It deliberately claims nothing about a fix. Aura has not written the change, does not know the
 * cause of the failure, and cannot verify a proposal until the change exists on an isolated
 * branch: every proposal carries [NOTE] saying so, and no step is invented when the observation
 * named no file.
 *
 * [queuesFollowUp] closes the self-referential loop this stage exposed. A gap-derived objective
 * verifies the branch `aura/self-dev-<id>-<slug>`, which only a proposed change creates — so
 * pinning it always fails as a configuration stop and its
 * [DevelopmentGapPolicy.SignalKind.UNVERIFIED_CANDIDATE] gap would be queued again under a new
 * objective id, forever. That stop is expected until the proposal is implemented, so it must not
 * become another objective; other kinds are real new observations and still are queued.
 *
 * The provenance is read from the objective's stored [ObjectiveOrigin], never from its
 * `sourceKey`: that key is another component's text and its format is not a contract this policy
 * may depend on. A row from before the origin column existed is backfilled by the 10 → 11
 * migration, so nothing here has to parse the key either.
 */
object DevelopmentProposalPolicy {

    /** One review-sized change: the steps are ordered and bounded, not a rewrite. */
    const val MAX_STEPS = 5

    /** Files a proposal may name; the observation's own paths are only ever read. */
    const val MAX_FILES = 6

    /** Said instead of listing files when the observation named none. */
    const val NO_FILES_NOTE =
        "The observation named no file, so Aura did not invent one; the first step is to find it."

    /** The honesty clause carried by every proposal and printed by [render]. */
    const val NOTE =
        "Aura has not made this change: it proposed the work and the evidence that would prove " +
            "it. The owner or the coding agent implements it on an isolated review branch, and " +
            "the existing pipeline must still produce a real test and build result for that " +
            "commit before the change counts as verified. Nothing is merged or deployed."

    data class Step(
        /** What to do next, in the order it must happen. */
        val instruction: String,
        /** What would show the step actually happened, in terms Aura can observe. */
        val verification: String,
    )

    data class Proposal(
        /**
         * The same stable capability key the verification run uses for this objective, so a run
         * of the implemented change is compared with the recorded baseline.
         */
        val capability: String,
        val title: String,
        /** The exact observation this proposal is about, kept so the owner can check it. */
        val evidence: String,
        val files: List<String>,
        val steps: List<Step>,
        val note: String = NOTE,
    )

    /** True when an objective was itself derived from an observed gap. */
    fun isGapDerived(origin: ObjectiveOrigin?): Boolean = origin == ObjectiveOrigin.GAP

    /**
     * The proposal for one observed gap, or null when the gap recorded no observation.
     *
     * The capability key is derived from the gap's title with the same rules the verification
     * plan uses, so the objective created from this gap and the run that verifies it are
     * compared on one capability rather than on two spellings of it.
     */
    fun propose(gap: DevelopmentGapPolicy.Gap): Proposal? {
        val evidence = gap.detail.trim()
        if (evidence.isBlank()) return null
        val files = gap.files.filter { it.isNotBlank() }.take(MAX_FILES)
        return Proposal(
            capability = SelfDevelopmentPolicy.plan(0L, gap.title).capability,
            title = gap.title,
            evidence = evidence,
            files = files,
            steps = stepsFor(gap.kind, files.take(MAX_STEPS)),
            note = NOTE,
        )
    }

    /**
     * True when an observed gap should become another objective.
     *
     * A missing candidate branch on an objective that was itself derived from a gap is the
     * expected state before its proposal is implemented, so queuing it again would repeat the
     * same approval-gated work under a new id without ever reaching a verified result. Every
     * other gap is a real new observation and is queued as before.
     */
    fun queuesFollowUp(
        objectiveOrigin: ObjectiveOrigin?,
        gap: DevelopmentGapPolicy.SignalKind?,
    ): Boolean = !(
        isGapDerived(objectiveOrigin) &&
            gap == DevelopmentGapPolicy.SignalKind.UNVERIFIED_CANDIDATE
        )

    /** One text block for the durable decision log, with every step's own check. */
    fun render(proposal: Proposal): String = buildString {
        append("Implementation proposal for '").append(proposal.title).append("'\n")
        append("Capability: ").append(proposal.capability).append('\n')
        append("Observed: ").append(proposal.evidence).append('\n')
        append("Files: ")
        append(if (proposal.files.isEmpty()) NO_FILES_NOTE else proposal.files.joinToString())
        append('\n')
        proposal.steps.forEachIndexed { index, step ->
            append(index + 1).append(". ").append(step.instruction)
            append(" — check: ").append(step.verification).append('\n')
        }
        append(proposal.note)
    }

    private fun stepsFor(
        kind: DevelopmentGapPolicy.SignalKind,
        files: List<String>,
    ): List<Step> {
        val where = files.firstOrNull()?.let { " in $it" } ?: ""
        return listOf(readStep(files)) + when (kind) {
            DevelopmentGapPolicy.SignalKind.BUILD_FAILED -> listOf(
                Step(
                    "Reproduce the build failure$where on the isolated candidate branch at its " +
                        "pinned commit.",
                    "The same build stage fails, so the failure is observed rather than guessed.",
                ),
                Step(
                    "Make the smallest change that removes the failure, and nothing else.",
                    "The same build stage passes at the new commit.",
                ),
                Step(
                    "Record the build result before and after the change.",
                    "Both results are stored for one pinned commit; a pass for another commit " +
                        "proves nothing about this one.",
                ),
            )
            DevelopmentGapPolicy.SignalKind.TESTS_FAILED -> listOf(
                Step(
                    "Reproduce the failing test(s)$where on the isolated candidate branch at " +
                        "its pinned commit.",
                    "The same test(s) fail, so the failure is observed rather than guessed.",
                ),
                Step(
                    "Make the smallest change that makes those tests pass, and nothing else.",
                    "The failing test(s) pass and every other test still passes.",
                ),
                Step(
                    "Record the test counts before and after the change.",
                    "Both counts are stored for one pinned commit, for example 3 failed before " +
                        "and 0 after.",
                ),
            )
            DevelopmentGapPolicy.SignalKind.NO_TESTS -> listOf(
                Step(
                    "Name the smallest useful automated test for the changed code$where.",
                    "One test exists that exercises that code and can run in the existing suite.",
                ),
                Step(
                    "Add that test on the isolated branch before the change is made.",
                    "The new test fails on the unchanged code, so it tests the change.",
                ),
                Step(
                    "Record the result with the change applied.",
                    "The same test passes, and both results are stored for one pinned commit.",
                ),
            )
            DevelopmentGapPolicy.SignalKind.UNVERIFIED_CANDIDATE -> listOf(
                Step(
                    "Create the isolated review branch with the proposed change$where.",
                    "The branch exists and pins to a commit. Aura cannot create it, so this " +
                        "step is the owner's or the coding agent's.",
                ),
                Step(
                    "Confirm the branch has the dispatchable test and build workflows that the " +
                        "preflight requires.",
                    "The preflight resolves the branch, the test workflow and the build workflow.",
                ),
                Step(
                    "Approve one verification run for that pinned commit.",
                    "The run records a real test result and a real build result for it.",
                ),
            )
            DevelopmentGapPolicy.SignalKind.UNTESTED_CHANGE -> listOf(
                Step(
                    "Add the smallest test that exercises the changed code$where.",
                    "The test runs in the existing suite and reports a count.",
                ),
                Step(
                    "Record the result before and after the change.",
                    "Both results are stored for one pinned commit.",
                ),
            )
            DevelopmentGapPolicy.SignalKind.OPEN_MARKER -> listOf(
                Step(
                    "Resolve the marker$where, or record why it must stay, on the isolated branch.",
                    "The marker no longer matches the read, or its recorded reason is stored.",
                ),
                Step(
                    "Record a test result and a build result for the change.",
                    "The run stores both results for the pinned commit.",
                ),
            )
        }
    }

    private fun readStep(files: List<String>): Step = if (files.isEmpty()) {
        Step(
            "Find the file the observation names and read it at the candidate branch.",
            "The read returns that file's content; if no file can be named, the observation is " +
                "not actionable yet and nothing is changed.",
        )
    } else {
        Step(
            "Read ${files.joinToString()} at the candidate branch, around the lines the " +
                "observation names.",
            "The read returns that content instead of an error.",
        )
    }
}

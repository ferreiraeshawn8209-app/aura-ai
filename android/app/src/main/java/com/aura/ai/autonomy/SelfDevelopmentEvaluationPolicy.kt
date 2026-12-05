package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity

/**
 * Turns a finished self-development run into evidence a later attempt can use, instead of only a
 * status:
 *
 * - a verified run is compared with the previous verified run on the same capability, using the
 *   numbers the pipeline already records (test counts and build duration);
 * - a blocked run becomes a retained lesson naming what stopped it.
 *
 * It is deliberately conservative. A difference is called an improvement only when a measured
 * metric moved in the better direction and no other measured metric moved in the worse one; two
 * conflicting signals are reported as inconclusive instead of being summed into a claim. A build
 * time counts as a change only when it is at least [MIN_BUILD_CHANGE_MS] and at least
 * [MIN_BUILD_CHANGE_FRACTION] of the baseline, because shared CI runners are noisy and a small
 * difference is not evidence. When either record lacks a measurement, nothing is inferred.
 *
 * These are behavioural measurements, not proof of quality. This policy never modifies model
 * weights, merges, or deploys anything, and no caller may report an improvement it did not
 * measure here.
 */
object SelfDevelopmentEvaluationPolicy {
    enum class Verdict { IMPROVED, REGRESSED, UNCHANGED, INCONCLUSIVE }

    /** The numbers the runner already writes into its two recorded result strings. */
    data class Measurement(
        val totalTests: Int,
        val passedTests: Int,
        val failedTests: Int,
        val buildDurationMs: Long,
    )

    data class Evaluation(
        val verdict: Verdict,
        /** One line for the durable activity log. */
        val message: String,
        /** The compared numbers and the concrete next step. */
        val detail: String,
    )

    /** A build-time difference below both this and [MIN_BUILD_CHANGE_FRACTION] is not a change. */
    const val MIN_BUILD_CHANGE_MS = 1_000L
    const val MIN_BUILD_CHANGE_FRACTION = 0.10

    /**
     * Written by [SelfDevelopmentRunner] when it records tests and the build, so parsing is
     * anchored to the exact shape Aura records rather than to free text a workflow may print.
     */
    private val TESTS = Regex("""^(\d+)/(\d+) passed, (\d+) failed, (\d+) skipped""")
    private val BUILD = Regex("""^build passed in (\d+) ms""")

    fun measure(run: SelfDevelopmentRunEntity): Measurement? {
        val tests = TESTS.find(run.testResult.trim()) ?: return null
        val build = BUILD.find(run.buildResult.trim()) ?: return null
        val passed = tests.groupValues[1].toIntOrNull() ?: return null
        val total = tests.groupValues[2].toIntOrNull() ?: return null
        val failed = tests.groupValues[3].toIntOrNull() ?: return null
        val duration = build.groupValues[1].toLongOrNull() ?: return null
        return Measurement(
            totalTests = total,
            passedTests = passed,
            failedTests = failed,
            buildDurationMs = duration,
        )
    }

    /**
     * Compares [run] with the previous verified run on the same capability. A null [previous]
     * means this is the capability's first verified run, which is recorded as the baseline instead
     * of as an improvement.
     */
    fun evaluate(
        run: SelfDevelopmentRunEntity,
        previous: SelfDevelopmentRunEntity?,
    ): Evaluation {
        val current = measure(run)
        if (previous == null) {
            return Evaluation(
                verdict = Verdict.INCONCLUSIVE,
                message = "First verified run on '${run.capability}'; recorded as the comparison baseline.",
                detail = buildString {
                    append("Baseline: ").append(describe(run, current)).append(". ")
                    append(
                        if (current != null) {
                            "A later verified run on this capability is compared with these numbers. "
                        } else {
                            "This record has no measurable test count or build duration, so it cannot " +
                                "serve as a numeric baseline. "
                        },
                    )
                    append("Roadmap: ")
                    append(
                        if (current != null) {
                            "the next objective on this capability must show a measured change before any " +
                                "change here is called an improvement."
                        } else {
                            "record a test count and a build duration so a later run can be compared."
                        },
                    )
                }.toString(),
            )
        }

        val base = measure(previous)
        if (current == null || base == null) {
            return Evaluation(
                verdict = Verdict.INCONCLUSIVE,
                message = "Cannot compare run ${run.id} with run ${previous.id} on '${run.capability}': " +
                    "a measurement is missing.",
                detail = buildString {
                    append("Baseline: ").append(describe(previous, base)).append(". ")
                    append("This run: ").append(describe(run, current)).append(". ")
                    append("A test count and a build duration are both needed before a difference is " +
                        "called an improvement. ")
                    append("Roadmap: record the missing measurement so the next verified run on " +
                        "this capability can be compared.")
                }.toString(),
            )
        }

        // Negative is better for both metrics: fewer failing tests, less build time.
        val failureDirection = when {
            current.failedTests < base.failedTests -> -1
            current.failedTests > base.failedTests -> 1
            else -> 0
        }
        val delta = current.buildDurationMs - base.buildDurationMs
        val threshold = maxOf(
            MIN_BUILD_CHANGE_MS,
            (base.buildDurationMs * MIN_BUILD_CHANGE_FRACTION).toLong(),
        )
        val buildDirection = when {
            delta <= -threshold -> -1
            delta >= threshold -> 1
            else -> 0
        }
        val verdict = when {
            // One metric better and the other worse is not an improvement, whichever way it leans.
            failureDirection != 0 && buildDirection != 0 && failureDirection != buildDirection ->
                Verdict.INCONCLUSIVE
            failureDirection < 0 || buildDirection < 0 -> Verdict.IMPROVED
            failureDirection > 0 || buildDirection > 0 -> Verdict.REGRESSED
            else -> Verdict.UNCHANGED
        }

        val message = when (verdict) {
            Verdict.IMPROVED ->
                "Measured improvement on '${run.capability}' over run ${previous.id}; retained as the comparison baseline."
            Verdict.REGRESSED ->
                "Measured regression on '${run.capability}' over run ${previous.id}; not retained as an improvement."
            Verdict.UNCHANGED ->
                "No measured change on '${run.capability}' over run ${previous.id}; not recorded as an improvement."
            Verdict.INCONCLUSIVE ->
                "Mixed measurement on '${run.capability}' over run ${previous.id}; not counted as an improvement."
        }
        val signedDelta = if (delta >= 0) "+$delta" else delta.toString()
        val detail = buildString {
            append("Baseline: ").append(describe(previous, base)).append(". ")
            append("This run: ").append(describe(run, current)).append(". ")
            append("Failed tests ${base.failedTests} -> ${current.failedTests}. ")
            append(
                "Build ${base.buildDurationMs} -> ${current.buildDurationMs} ms ($signedDelta); " +
                    "a build change counts only at $threshold ms or more. ",
            )
            append("Coverage: ${base.totalTests} -> ${current.totalTests} test(s). ")
            append("Verdict: ${verdict.name.lowercase()}. ")
            append("Roadmap: ")
            append(
                when (verdict) {
                    Verdict.IMPROVED ->
                        "keep this run as the baseline for the next comparison; merging still needs the " +
                            "owner's approval."
                    Verdict.REGRESSED ->
                        "the owner must review the regression before this branch is merged, and the " +
                            "previous run stays the baseline."
                    Verdict.UNCHANGED ->
                        "the next objective on this capability must show a measured change, or it is not an " +
                            "improvement."
                    Verdict.INCONCLUSIVE ->
                        "resolve the conflicting numbers (or record the missing measurement) before any " +
                            "change here is called an improvement."
                },
            )
        }
        return Evaluation(verdict, message, detail)
    }

    /** One line naming the branch and the stop, for the activity log. */
    fun lessonMessage(run: SelfDevelopmentRunEntity): String =
        "Lesson retained for '${run.branch}' after a blocked run; the next attempt must change what the stop recorded."

    /** What stopped the run, and the concrete next step, kept after the run is no longer active. */
    fun lesson(run: SelfDevelopmentRunEntity): String = buildString {
        append("Branch: ").append(run.branch).append('\n')
        append("Starts: ").append(run.starts).append('/')
            .append(SelfDevelopmentRunPolicy.MAX_STARTS).append('\n')
        append("Stop: ").append(run.lastError.ifBlank { "no reason recorded" }).append('\n')
        append("Observed gap: ").append(
            run.gapKind ?: "none recorded (this stop was not an observation about the code)",
        ).append('\n')
        append("Failure class: ").append(run.failureKind ?: "not classified").append('\n')
        append("Roadmap: ").append(
            if (run.gapKind != null) {
                "fix the recorded gap on this branch, then approve a new verification; re-running the " +
                    "same commit unchanged would hit the same evidence."
            } else {
                "restore the missing input or tooling and approve a new verification; nothing about " +
                    "the code was disproved by this stop."
            },
        )
    }

    private fun describe(run: SelfDevelopmentRunEntity, measurement: Measurement?): String {
        val commit = run.candidateSha?.take(12) ?: "unrecorded commit"
        if (measurement == null) return "run ${run.id} at $commit has no measurable result recorded"
        return "run ${run.id} at $commit: tests ${measurement.passedTests}/${measurement.totalTests} " +
            "passed, ${measurement.failedTests} failed; build ${measurement.buildDurationMs} ms"
    }
}

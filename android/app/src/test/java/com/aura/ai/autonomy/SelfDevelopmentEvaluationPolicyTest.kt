package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfDevelopmentEvaluationPolicyTest {
    private val branch = "aura/self-dev-7-improve-memory-recall"
    private val sha = "abcdef1234567890abcdef1234567890abcdef12"

    private fun run(
        id: Long,
        tests: String,
        build: String,
        objectiveId: Long = id,
        capability: String = "improve-memory-recall",
        status: SelfDevelopmentRunStatus = SelfDevelopmentRunStatus.VERIFIED,
        gapKind: DevelopmentGapPolicy.SignalKind? = null,
        failureKind: String? = null,
        lastError: String = "",
    ) = SelfDevelopmentRunEntity(
        id = id,
        objectiveId = objectiveId,
        branch = branch,
        capability = capability,
        status = status.name,
        candidateSha = sha,
        testResult = tests,
        buildResult = build,
        gapKind = gapKind?.name,
        failureKind = failureKind,
        lastError = lastError,
        starts = 1,
        startedAt = 0,
        updatedAt = 0,
        finishedAt = 0,
    )

    private fun verified(
        id: Long,
        failed: Int,
        buildMs: Long,
        total: Int = 5,
        objectiveId: Long = id,
    ) = run(
        id = id,
        tests = "$total/$total passed, $failed failed, 0 skipped at ${sha.take(12)}",
        build = "build passed in $buildMs ms on ${sha.take(12)}",
        objectiveId = objectiveId,
    )

    @Test
    fun aFirstVerifiedRunBecomesTheBaselineInsteadOfAnImprovement() {
        val evaluation = SelfDevelopmentEvaluationPolicy.evaluate(verified(1, 0, 1450), previous = null)

        assertEquals(SelfDevelopmentEvaluationPolicy.Verdict.INCONCLUSIVE, evaluation.verdict)
        assertTrue(evaluation.message.contains("baseline"))
        assertTrue(evaluation.detail.contains("1450"))
        assertTrue(evaluation.detail.contains("the next objective on this capability must show a measured change"))
        assertFalse(evaluation.detail.contains("Verdict:"))
    }

    @Test
    fun fewerFailingTestsAreAnImprovementProvenWithTheNumbers() {
        val evaluation = SelfDevelopmentEvaluationPolicy.evaluate(
            verified(9, failed = 0, buildMs = 1380, objectiveId = 9),
            previous = verified(4, failed = 2, buildMs = 1450, objectiveId = 4),
        )

        assertEquals(SelfDevelopmentEvaluationPolicy.Verdict.IMPROVED, evaluation.verdict)
        assertTrue(evaluation.message.contains("improvement"))
        assertTrue(evaluation.message.contains("run 4"))
        assertTrue(evaluation.detail.contains("Failed tests 2 -> 0"))
        assertTrue(evaluation.detail.contains("Build 1450 -> 1380 ms (-70)"))
        assertTrue(evaluation.detail.contains("a build change counts only at 1000 ms or more"))
        assertTrue(evaluation.detail.contains("Verdict: improved"))
        assertTrue(evaluation.detail.contains("merging still needs the owner's approval"))
    }

    @Test
    fun moreFailingTestsAreARegressionAndAreNotRetained() {
        val evaluation = SelfDevelopmentEvaluationPolicy.evaluate(
            verified(9, failed = 3, buildMs = 1400),
            previous = verified(4, failed = 0, buildMs = 1400),
        )

        assertEquals(SelfDevelopmentEvaluationPolicy.Verdict.REGRESSED, evaluation.verdict)
        assertTrue(evaluation.message.contains("regression"))
        assertTrue(evaluation.message.contains("not retained"))
        assertTrue(evaluation.detail.contains("Failed tests 0 -> 3"))
        assertTrue(evaluation.detail.contains("previous run stays the baseline"))
    }

    @Test
    fun aMeaningfullyFasterBuildIsAnImprovementOnItsOwn() {
        val evaluation = SelfDevelopmentEvaluationPolicy.evaluate(
            verified(9, failed = 0, buildMs = 4000),
            previous = verified(4, failed = 0, buildMs = 5000),
        )

        assertEquals(SelfDevelopmentEvaluationPolicy.Verdict.IMPROVED, evaluation.verdict)
        assertTrue(evaluation.detail.contains("Build 5000 -> 4000 ms (-1000)"))
    }

    @Test
    fun aBuildDifferenceBelowBothThresholdsIsNotCountedAsAChange() {
        // 100 ms of a 5,000 ms baseline is both under 1,000 ms and under 10%.
        val evaluation = SelfDevelopmentEvaluationPolicy.evaluate(
            verified(9, failed = 0, buildMs = 4900),
            previous = verified(4, failed = 0, buildMs = 5000),
        )

        assertEquals(SelfDevelopmentEvaluationPolicy.Verdict.UNCHANGED, evaluation.verdict)
        assertTrue(evaluation.message.contains("No measured change"))
        assertTrue(evaluation.detail.contains("Build 5000 -> 4900 ms (-100)"))
    }

    @Test
    fun oneMetricBetterAndTheOtherWorseIsInconclusiveNotAnImprovement() {
        val evaluation = SelfDevelopmentEvaluationPolicy.evaluate(
            verified(9, failed = 0, buildMs = 3000),
            previous = verified(4, failed = 2, buildMs = 1000),
        )

        assertEquals(SelfDevelopmentEvaluationPolicy.Verdict.INCONCLUSIVE, evaluation.verdict)
        assertTrue(evaluation.message.contains("Mixed measurement"))
        assertTrue(evaluation.detail.contains("resolve the conflicting numbers"))
    }

    @Test
    fun aRecordWithoutTheRecordedNumbersIsNotCompared() {
        val evaluation = SelfDevelopmentEvaluationPolicy.evaluate(
            run(id = 9, tests = "all good", build = "build passed", objectiveId = 9),
            previous = verified(4, failed = 0, buildMs = 1000),
        )

        assertEquals(SelfDevelopmentEvaluationPolicy.Verdict.INCONCLUSIVE, evaluation.verdict)
        assertTrue(evaluation.message.contains("a measurement is missing"))
        assertTrue(evaluation.detail.contains("has no measurable result recorded"))
        assertTrue(evaluation.detail.contains("record the missing measurement"))
    }

    @Test
    fun aBlockedRunRetainsTheLessonThatStoppedIt() {
        val blocked = run(
            id = 4,
            tests = "",
            build = "",
            status = SelfDevelopmentRunStatus.BLOCKED,
            gapKind = DevelopmentGapPolicy.SignalKind.TESTS_FAILED,
            failureKind = "CODE",
            lastError = "2 test(s) failed at abcdef123456; the change is not verified.",
        )

        val lesson = SelfDevelopmentEvaluationPolicy.lesson(blocked)

        assertTrue(lesson.contains("Branch: $branch"))
        assertTrue(lesson.contains("Stop: 2 test(s) failed"))
        assertTrue(lesson.contains("Observed gap: TESTS_FAILED"))
        assertTrue(lesson.contains("Failure class: CODE"))
        assertTrue(lesson.contains("re-running the same commit unchanged would hit the same evidence"))
        assertTrue(SelfDevelopmentEvaluationPolicy.lessonMessage(blocked).contains("Lesson retained"))
    }

    @Test
    fun aToolingStopRetainsThatItWasNotAVerdictOnTheCode() {
        val blocked = run(
            id = 4,
            tests = "",
            build = "",
            status = SelfDevelopmentRunStatus.BLOCKED,
            failureKind = "UNAVAILABLE",
            lastError = "Tests could not run (GitHub temporarily unavailable).",
        )

        val lesson = SelfDevelopmentEvaluationPolicy.lesson(blocked)

        assertNull(blocked.gapKind)
        assertTrue(lesson.contains("none recorded"))
        assertTrue(lesson.contains("nothing about the code was disproved"))
    }
}

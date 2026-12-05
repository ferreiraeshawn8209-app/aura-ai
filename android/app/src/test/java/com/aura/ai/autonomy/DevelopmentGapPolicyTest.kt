package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.ObjectiveCategory
import com.aura.ai.data.local.entity.ObjectivePriority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DevelopmentGapPolicyTest {
    @Test
    fun observedFailuresBecomeHighPriorityGatedDevelopmentTasks() {
        val gaps = DevelopmentGapPolicy.identify(
            listOf(
                DevelopmentGapPolicy.Signal(
                    DevelopmentGapPolicy.SignalKind.BUILD_FAILED,
                    "compileDebugKotlin failed: unresolved reference",
                ),
                DevelopmentGapPolicy.Signal(
                    DevelopmentGapPolicy.SignalKind.OPEN_MARKER,
                    "TODO: replace the stub with a real implementation",
                    path = "app/src/main/Foo.kt",
                ),
            ),
        )

        val build = gaps.first()
        assertEquals(ObjectivePriority.HIGH, build.priority)
        assertTrue(build.title.contains("failing build"))

        val todo = gaps.single { it.sourceKey.contains("open_marker") }
        val seed = todo.toSeed()
        assertEquals(ObjectiveCategory.SELF_DEVELOPMENT, seed.category)
        assertTrue("code work must always be owner-gated", seed.requiresApproval)
        assertEquals(todo.sourceKey, seed.key)
        assertTrue(seed.title.contains("Foo.kt"))
    }

    @Test
    fun theSameGapObservedTwiceProducesOneStableTask() {
        val signal = DevelopmentGapPolicy.Signal(
            DevelopmentGapPolicy.SignalKind.TESTS_FAILED,
            "3 tests failed",
            path = "app/src/test/FooTest.kt",
        )

        val first = DevelopmentGapPolicy.identify(listOf(signal))
        val second = DevelopmentGapPolicy.identify(listOf(signal, signal.copy(detail = "3 tests failed after retry")))

        assertEquals(1, second.size)
        assertEquals(first.single().sourceKey, second.single().sourceKey)
    }

    @Test
    fun blankOrUnexplainedSignalsAreIgnoredInsteadOfInventingWork() {
        val gaps = DevelopmentGapPolicy.identify(
            listOf(
                DevelopmentGapPolicy.Signal(DevelopmentGapPolicy.SignalKind.NO_TESTS, "   "),
                DevelopmentGapPolicy.Signal(DevelopmentGapPolicy.SignalKind.UNTESTED_CHANGE, ""),
            ),
        )

        assertTrue(gaps.isEmpty())
    }

    @Test
    fun moreSevereGapsAreOrderedFirst() {
        val gaps = DevelopmentGapPolicy.identify(
            listOf(
                DevelopmentGapPolicy.Signal(DevelopmentGapPolicy.SignalKind.OPEN_MARKER, "TODO: tidy docs"),
                DevelopmentGapPolicy.Signal(DevelopmentGapPolicy.SignalKind.NO_TESTS, "No test workflow exists"),
                DevelopmentGapPolicy.Signal(DevelopmentGapPolicy.SignalKind.TESTS_FAILED, "2 unit tests failed"),
            ),
        )

        assertEquals(DevelopmentGapPolicy.SignalKind.TESTS_FAILED.name.lowercase(), gaps.first().sourceKey.split(':')[1])
        assertFalse(gaps.first().priority.ordinal < ObjectivePriority.NORMAL.ordinal)
    }
}

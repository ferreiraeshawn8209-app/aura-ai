package com.aura.ai.research

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchRetryPolicyTest {
    @Test
    fun retriesTransientDailyFailuresButStopsAfterTheConfiguredLimit() {
        val failed = ResearchBatchResult(attempted = 2, completed = 1)

        assertTrue(ResearchRetryPolicy.shouldRetry(failed, runAttemptCount = 0))
        assertTrue(ResearchRetryPolicy.shouldRetry(failed, runAttemptCount = 1))
        assertFalse(ResearchRetryPolicy.shouldRetry(failed, runAttemptCount = 2))
    }

    @Test
    fun doesNotRetrySuccessfulOrEmptyDailyRuns() {
        assertFalse(
            ResearchRetryPolicy.shouldRetry(
                ResearchBatchResult(attempted = 1, completed = 1),
                runAttemptCount = 0,
            ),
        )
        assertFalse(
            ResearchRetryPolicy.shouldRetry(
                ResearchBatchResult(attempted = 0, completed = 0),
                runAttemptCount = 0,
            ),
        )
    }

    @Test
    fun manualRunsGetTheSameBoundedRetryForTransientFailures() {
        assertTrue(ResearchRetryPolicy.shouldRetryFailure(failed = true, runAttemptCount = 0))
        assertFalse(ResearchRetryPolicy.shouldRetryFailure(failed = true, runAttemptCount = 2))
        assertFalse(ResearchRetryPolicy.shouldRetryFailure(failed = false, runAttemptCount = 0))
    }
}

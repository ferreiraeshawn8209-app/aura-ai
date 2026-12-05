package com.aura.ai.autonomy

import com.aura.ai.coding.domain.FailureClass
import com.aura.ai.coding.domain.GitHubApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * WorkManager retries are only safe when a retry can plausibly help and the number of attempts is
 * bounded. These tests pin both halves: which failures retry, how many times, and that a permanent
 * failure is reported once with evidence instead of looping in the background forever.
 */
class MissionCyclePolicyTest {
    @Test
    fun aTransientNetworkFailureRetriesUpToItsBoundAndThenStops() = runBlocking {
        val reports = mutableListOf<String>()
        val report: suspend (String, String) -> Unit = { message, _ -> reports += message }

        assertEquals(
            CycleOutcome.RETRY,
            MissionCyclePolicy.execute(attempt = 0, report = report) { throw SocketTimeoutException("timeout") },
        )
        assertEquals(
            CycleOutcome.RETRY,
            MissionCyclePolicy.execute(attempt = 1, report = report) { throw IOException("connection reset") },
        )
        assertEquals(
            CycleOutcome.FAIL,
            MissionCyclePolicy.execute(attempt = 2, report = report) { throw IOException("connection reset") },
        )

        // Two retries, then a reported stop: three attempts, never more.
        assertEquals(1, reports.size)
        assertTrue(reports.single().contains("temporary network or storage problem"))
        assertTrue(reports.single().contains("will not be retried"))
    }

    @Test
    fun aTemporaryGitHubFailureRetriesWithinItsOwnLowerBound() = runBlocking {
        val reports = mutableListOf<String>()
        val report: suspend (String, String) -> Unit = { message, _ -> reports += message }
        val outage = { throw GitHubApiException(503, message = "GitHub returned HTTP 503.") }

        assertEquals(CycleOutcome.RETRY, MissionCyclePolicy.execute(attempt = 0, report = report) { outage() })
        assertEquals(CycleOutcome.FAIL, MissionCyclePolicy.execute(attempt = 1, report = report) { outage() })
        assertEquals(1, reports.size)
        assertTrue(reports.single().contains("temporary GitHub problem"))
    }

    @Test
    fun aRejectedCredentialStopsOnTheFirstFailure() = runBlocking {
        val reports = mutableListOf<String>()

        val outcome = MissionCyclePolicy.execute(
            attempt = 0,
            report = { message, _ -> reports += message },
        ) { throw GitHubApiException(401, message = "Bad credentials") }

        assertEquals(CycleOutcome.FAIL, outcome)
        assertTrue(reports.single().contains("credential rejected"))
        assertEquals(
            CycleFailure.AUTH,
            MissionCyclePolicy.classify(GitHubApiException(401, message = "Bad credentials")),
        )
        assertFalse(CycleFailure.AUTH.retryable)
    }

    @Test
    fun aConfigurationFailureIsReportedInsteadOfRetried() = runBlocking {
        val reports = mutableListOf<String>()

        val outcome = MissionCyclePolicy.execute(
            attempt = 0,
            report = { message, _ -> reports += message },
        ) { throw UnsupportedOperationException("no dispatchable workflow") }

        assertEquals(CycleOutcome.FAIL, outcome)
        assertEquals(CycleFailure.CONFIGURATION, MissionCyclePolicy.classify(UnsupportedOperationException()))
        assertTrue(reports.single().contains("configuration problem"))
    }

    @Test
    fun anInvalidObjectiveStateIsReportedInsteadOfRetried() = runBlocking {
        val reports = mutableListOf<String>()

        val outcome = MissionCyclePolicy.execute(
            attempt = 0,
            report = { message, _ -> reports += message },
        ) { throw IllegalArgumentException("objective 7 is not awaiting approval") }

        assertEquals(CycleOutcome.FAIL, outcome)
        assertEquals(CycleFailure.INVALID_STATE, MissionCyclePolicy.classify(IllegalArgumentException()))
        assertTrue(reports.single().contains("invalid objective state"))
    }

    @Test
    fun anUnexpectedDefectIsCapturedWithEvidenceAndNotRetried() = runBlocking {
        val details = mutableListOf<String>()

        val outcome = MissionCyclePolicy.execute(
            attempt = 0,
            report = { _, detail -> details += detail },
        ) { throw IllegalStateException("unexpected null objective") }

        assertEquals(CycleOutcome.FAIL, outcome)
        assertEquals(CycleFailure.PROGRAMMING, MissionCyclePolicy.classify(IllegalStateException()))
        // The evidence names the failure and where it came from, so it can be diagnosed later.
        assertTrue(details.single().contains("IllegalStateException"))
        assertTrue(details.single().contains("unexpected null objective"))
        assertTrue(details.single().contains("MissionCyclePolicyTest"))
    }

    @Test
    fun aSuccessfulCycleReportsNothing() = runBlocking {
        var reports = 0

        val outcome = MissionCyclePolicy.execute(
            attempt = 0,
            report = { _, _ -> reports++ },
        ) { }

        assertEquals(CycleOutcome.SUCCESS, outcome)
        assertEquals(0, reports)
    }

    @Test
    fun cancellationIsPropagatedInsteadOfBeingTreatedAsAFailure() {
        val error = assertThrows(CancellationException::class.java) {
            runBlocking {
                MissionCyclePolicy.execute(attempt = 0) {
                    throw CancellationException("worker cancelled")
                }
            }
        }
        assertTrue(error is CancellationException)
    }

    @Test
    fun aStoredDiagnosticCannotLeakATokenAndIsBounded() {
        val token = "ghp_" + "a".repeat(36)
        val detail = MissionCyclePolicy.diagnostic(IllegalStateException("failed with $token " + "x".repeat(5_000)))

        assertFalse(detail.contains(token))
        assertTrue(detail.contains("[redacted]"))
        assertTrue(detail.length <= MissionCyclePolicy.MAX_DIAGNOSTIC_CHARS)
    }

    @Test
    fun onlyTheTwoTemporaryClassesAreRetryableAndBothAreBounded() {
        val retryable = CycleFailure.entries.filter { it.retryable }

        assertEquals(listOf(CycleFailure.TRANSIENT, CycleFailure.GITHUB_TEMPORARY), retryable)
        assertTrue(retryable.all { it.maxAttempts in 2..3 })
        // A code failure is a verdict about the change, not a reason to run the cycle again.
        assertTrue(FailureClass.CODE.blamesTheCode)
    }
}

package com.aura.ai.autonomy

import com.aura.ai.coding.domain.FailureClass
import com.aura.ai.coding.domain.GitHubApiException
import kotlinx.coroutines.CancellationException
import java.io.IOException

/** What one mission cycle told WorkManager to do next. */
enum class CycleOutcome { SUCCESS, RETRY, FAIL }

/**
 * Why a mission cycle failed, and whether retrying can plausibly help.
 *
 * [maxAttempts] counts total runs, not retries: a class with 3 attempts is tried, retried, and
 * then reported instead of retried again. A permanent class has 0, so it is reported on the first
 * failure and can never become an endless retry loop.
 */
enum class CycleFailure(val label: String, val maxAttempts: Int) {
    NONE("no failure", 0),
    TRANSIENT("temporary network or storage problem", 3),
    GITHUB_TEMPORARY("temporary GitHub problem", 2),
    AUTH("GitHub credential rejected", 0),
    CONFIGURATION("configuration problem", 0),
    INVALID_STATE("invalid objective state", 0),
    PROGRAMMING("unexpected defect", 0);

    val retryable: Boolean get() = maxAttempts > 0
}

/**
 * Turns an exception from one mission cycle into a WorkManager result policy.
 *
 * The rule that matters: only a failure a retry can plausibly fix is retried, and even then only
 * a bounded number of times. Everything else — a rejected token, a misconfigured repository, an
 * invalid state transition, or a defect in Aura itself — is recorded with its diagnostic evidence
 * and reported to WorkManager as a permanent failure, so it cannot retry forever in the
 * background.
 *
 * Cancellation is never classified: it is rethrown so WorkManager's own cancellation semantics
 * apply and a cancelled cycle leaves its durable run resumable.
 */
object MissionCyclePolicy {
    /** Defensive bound on stored diagnostics; a stack trace is evidence, not a log dump. */
    const val MAX_DIAGNOSTIC_CHARS = 2_000

    private val SECRET_PATTERN = Regex("\\b(?:gh[pousr]_[A-Za-z0-9_]{20,}|github_pat_[A-Za-z0-9_]{20,})\\b")

    fun classify(error: Throwable): CycleFailure = when (error) {
        is GitHubApiException -> when (error.failureClass) {
            FailureClass.RATE_LIMITED,
            FailureClass.UNAVAILABLE,
            FailureClass.API_ERROR,
            -> CycleFailure.GITHUB_TEMPORARY
            FailureClass.AUTH -> CycleFailure.AUTH
            FailureClass.CONFIGURATION -> CycleFailure.CONFIGURATION
            else -> CycleFailure.PROGRAMMING
        }
        // A dropped connection or a locked database can succeed on the next attempt.
        is IOException -> CycleFailure.TRANSIENT
        is android.database.SQLException -> CycleFailure.TRANSIENT
        // `require` guards encode state invariants: reaching one means the objective's state is
        // not what the caller assumed.
        is IllegalArgumentException -> CycleFailure.INVALID_STATE
        is UnsupportedOperationException -> CycleFailure.CONFIGURATION
        else -> CycleFailure.PROGRAMMING
    }

    /**
     * Runs one cycle and decides what to report. [report] is called only for a permanent failure,
     * so a transient blip does not fill the activity log, and a permanent one is always visible.
     */
    suspend fun execute(
        attempt: Int,
        report: suspend (message: String, detail: String) -> Unit = { _, _ -> },
        cycle: suspend () -> Unit,
    ): CycleOutcome {
        try {
            cycle()
            return CycleOutcome.SUCCESS
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            val failure = classify(error)
            val attemptsUsed = attempt + 1
            if (failure.retryable && attemptsUsed < failure.maxAttempts) return CycleOutcome.RETRY
            report(
                "Mission cycle stopped: ${failure.label}. It will not be retried automatically.",
                diagnostic(error),
            )
            return CycleOutcome.FAIL
        }
    }

    /** Bounded, secret-free evidence for a permanent stop. */
    fun diagnostic(error: Throwable): String {
        val rendered = buildString {
            append(error::class.java.simpleName)
            error.message?.takeIf(String::isNotBlank)?.let { append(": ").append(it) }
            val frames = error.stackTrace.take(12)
            if (frames.isNotEmpty()) {
                append('\n')
                frames.forEach { frame -> append("  at ").append(frame).append('\n') }
            }
        }
        return SECRET_PATTERN.replace(rendered, "[redacted]").take(MAX_DIAGNOSTIC_CHARS)
    }
}

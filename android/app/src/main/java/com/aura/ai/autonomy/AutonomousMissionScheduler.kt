package com.aura.ai.autonomy

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AutonomousMissionScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun sync(enabled: Boolean) {
        val manager = WorkManager.getInstance(context)
        if (!enabled) {
            manager.cancelUniqueWork(PERIODIC_WORK_NAME)
            return
        }
        manager.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<AutonomousMissionWorker>(15, TimeUnit.MINUTES).build(),
        )
    }

    /**
     * Queues one immediate cycle without cancelling a cycle that is already running.
     *
     * Cancelling a running verification leaves its run lease held until it expires, so the
     * replacement could not take that run over and the owner's action would appear to do nothing
     * for up to 20 minutes. Appending keeps the running cycle intact and runs this one after it,
     * when the lease has been released normally.
     */
    fun runNow() {
        WorkManager.getInstance(context).enqueueUniqueWork(
            NOW_WORK_NAME,
            IMMEDIATE_CYCLE_POLICY,
            OneTimeWorkRequestBuilder<AutonomousMissionWorker>().build(),
        )
    }

    companion object {
        const val PERIODIC_WORK_NAME = "aura-master-mission"
        const val NOW_WORK_NAME = "aura-master-mission-now"

        /**
         * The policy for an owner-requested cycle. Kept here so a test can assert that a running
         * cycle is never cancelled; `REPLACE` is the regression this guards against.
         */
        val IMMEDIATE_CYCLE_POLICY: ExistingWorkPolicy = ExistingWorkPolicy.APPEND_OR_REPLACE
    }
}

/**
 * Runs one mission cycle and reports a result WorkManager can act on.
 *
 * Permanent failures are reported as `Result.failure()` after their diagnostic evidence is
 * stored, so a rejected token or a defect cannot retry in the background forever. Only a
 * transient class retries, and only up to its bounded attempt budget.
 */
@HiltWorker
class AutonomousMissionWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: AutonomousMissionRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (
        MissionCyclePolicy.execute(
            attempt = runAttemptCount,
            report = { message, detail -> repository.recordCycleFailure(message, detail) },
        ) {
            repository.runCycle()
        }
    ) {
        CycleOutcome.SUCCESS -> Result.success()
        CycleOutcome.RETRY -> Result.retry()
        CycleOutcome.FAIL -> Result.failure()
    }
}

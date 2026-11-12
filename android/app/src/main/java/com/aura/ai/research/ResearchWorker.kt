package com.aura.ai.research

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.aura.ai.data.local.dao.ResearchDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

@HiltWorker
class ResearchWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val runner: ResearchRunner,
    private val researchDao: ResearchDao,
    private val notifier: ResearchUpdateNotifier,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val goalId = inputData.getLong(INPUT_GOAL_ID, -1L)
        if (goalId > 0L) {
            val completed = runner.runGoal(goalId, force = true)
            if (ResearchRetryPolicy.shouldRetryFailure(!completed, runAttemptCount)) Result.retry()
            else {
                notifier.showGoalUpdate(researchDao.latestReportForGoal(goalId))
                Result.success()
            }
        } else {
            val result = runner.runDueGoals()
            if (ResearchRetryPolicy.shouldRetry(result, runAttemptCount)) {
                Result.retry()
            } else {
                notifier.showDailyUpdate(result)
                Result.success()
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Result.retry()
    }

    companion object {
        const val INPUT_GOAL_ID = "research_goal_id"
    }
}

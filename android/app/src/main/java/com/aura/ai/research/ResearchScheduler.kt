package com.aura.ai.research

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.aura.ai.data.local.dao.ResearchDao
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ResearchScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ResearchDao,
) {
    suspend fun syncSchedule() {
        val manager = WorkManager.getInstance(context)
        if (dao.enabledGoalCount() == 0) {
            manager.cancelUniqueWork(DAILY_WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<ResearchWorker>(24, TimeUnit.HOURS)
            .setConstraints(networkConstraints())
            .setBackoffCriteria( androidx.work.BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .addTag(RESEARCH_WORK_TAG)
            .build()
        manager.enqueueUniquePeriodicWork(DAILY_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun runNow(goalId: Long) {
        val request = OneTimeWorkRequestBuilder<ResearchWorker>()
            .setInputData(Data.Builder().putLong(ResearchWorker.INPUT_GOAL_ID, goalId).build())
            .setConstraints(networkConstraints())
            .addTag(RESEARCH_WORK_TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "aura-research-manual-$goalId",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    private fun networkConstraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    companion object {
        const val DAILY_WORK_NAME = "aura-research-daily"
        const val RESEARCH_WORK_TAG = "aura-research"
    }
}

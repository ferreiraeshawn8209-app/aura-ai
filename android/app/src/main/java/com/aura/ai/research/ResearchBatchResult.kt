package com.aura.ai.research

import com.aura.ai.data.local.entity.ResearchReportEntity

internal data class ResearchBatchResult(
    val attempted: Int,
    val completed: Int,
) {
    val failed: Int get() = (attempted - completed).coerceAtLeast(0)
}

internal object ResearchNotificationPolicy {
    fun message(result: ResearchBatchResult): String? {
        if (result.attempted <= 0) return null
        return when {
            result.completed > 0 && result.failed > 0 ->
                "${result.completed} update${if (result.completed == 1) "" else "s"} ready; ${result.failed} need attention."
            result.completed > 0 ->
                "${result.completed} daily update${if (result.completed == 1) "" else "s"} ready to review."
            else -> "Today's update needs attention. Open Aura to review the report."
        }
    }

    fun goalMessage(report: ResearchReportEntity): String? = when (report.status.uppercase()) {
        "COMPLETE" -> "Your research update is ready to review in Aura."
        "FAILED" -> "Aura couldn't complete a research update. Open Research for details."
        else -> null
    }
}

internal enum class ResearchNotificationAccessAction {
    REQUEST_PERMISSION,
    OPEN_SETTINGS,
    NONE,
}

internal object ResearchNotificationAccessPolicy {
    fun action(
        runtimePermissionGranted: Boolean,
        appNotificationsEnabled: Boolean,
        researchChannelEnabled: Boolean,
    ): ResearchNotificationAccessAction = when {
        !runtimePermissionGranted -> ResearchNotificationAccessAction.REQUEST_PERMISSION
        !appNotificationsEnabled || !researchChannelEnabled -> ResearchNotificationAccessAction.OPEN_SETTINGS
        else -> ResearchNotificationAccessAction.NONE
    }
}

internal object ResearchRetryPolicy {
    const val MAX_AUTOMATIC_RETRIES = 2

    fun shouldRetry(result: ResearchBatchResult, runAttemptCount: Int): Boolean =
        shouldRetryFailure(result.failed > 0, runAttemptCount)

    fun shouldRetryFailure(failed: Boolean, runAttemptCount: Int): Boolean =
        failed && runAttemptCount in 0 until MAX_AUTOMATIC_RETRIES
}

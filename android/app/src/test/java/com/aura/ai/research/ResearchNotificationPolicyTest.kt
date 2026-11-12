package com.aura.ai.research

import com.aura.ai.data.local.entity.ResearchReportEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResearchNotificationPolicyTest {
    @Test
    fun reportsReadyAndFailedDailyUpdatesClearly() {
        assertEquals(
            "1 daily update ready to review.",
            ResearchNotificationPolicy.message(ResearchBatchResult(attempted = 1, completed = 1)),
        )
        assertEquals(
            "1 update ready; 1 need attention.",
            ResearchNotificationPolicy.message(ResearchBatchResult(attempted = 2, completed = 1)),
        )
        assertEquals(
            "Today's update needs attention. Open Aura to review the report.",
            ResearchNotificationPolicy.message(ResearchBatchResult(attempted = 1, completed = 0)),
        )
    }

    @Test
    fun doesNotNotifyWhenThereWasNoDueWork() {
        assertNull(ResearchNotificationPolicy.message(ResearchBatchResult(attempted = 0, completed = 0)))
    }

    @Test
    fun goalNotificationsReportCompletionWithoutExposingResearchContent() {
        val report = ResearchReportEntity(
            goalId = 7,
            topic = "Private business strategy",
            status = "COMPLETE",
            summary = "Sensitive research findings",
        )

        assertEquals(
            "Your research update is ready to review in Aura.",
            ResearchNotificationPolicy.goalMessage(report),
        )
    }

    @Test
    fun failedGoalNotificationPointsToResearchDetailsWithoutExposingError() {
        val report = ResearchReportEntity(
            goalId = 7,
            topic = "Private business strategy",
            status = "FAILED",
            error = "Sensitive provider error details",
        )

        assertEquals(
            "Aura couldn't complete a research update. Open Research for details.",
            ResearchNotificationPolicy.goalMessage(report),
        )
    }

    @Test
    fun doesNotNotifyWhileAResearchReportIsRunning() {
        val report = ResearchReportEntity(goalId = 7, topic = "SEO", status = "RUNNING")

        assertNull(ResearchNotificationPolicy.goalMessage(report))
    }

    @Test
    fun notificationAccessRequestsRuntimePermissionBeforeOpeningSettings() {
        assertEquals(
            ResearchNotificationAccessAction.REQUEST_PERMISSION,
            ResearchNotificationAccessPolicy.action(false, true, true),
        )
    }

    @Test
    fun notificationAccessOpensSettingsWhenAppOrResearchChannelIsDisabled() {
        assertEquals(
            ResearchNotificationAccessAction.OPEN_SETTINGS,
            ResearchNotificationAccessPolicy.action(true, false, true),
        )
        assertEquals(
            ResearchNotificationAccessAction.OPEN_SETTINGS,
            ResearchNotificationAccessPolicy.action(true, true, false),
        )
    }

    @Test
    fun notificationAccessNeedsNoActionWhenAllControlsAreEnabled() {
        assertEquals(
            ResearchNotificationAccessAction.NONE,
            ResearchNotificationAccessPolicy.action(true, true, true),
        )
    }
}

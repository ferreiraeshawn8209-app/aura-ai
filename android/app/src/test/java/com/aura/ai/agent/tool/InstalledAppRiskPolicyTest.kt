package com.aura.ai.agent.tool

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertNull

class InstalledAppRiskPolicyTest {
    @Test
    fun `flags an app with enabled notification access and explains the signal`() {
        val finding = InstalledAppRiskPolicy.finding(
            packageName = "example.spy",
            appLabel = "Example app",
            installerPackageName = "com.android.vending",
            sensitivePermissions = emptyList(),
            accessibilityEnabled = false,
            notificationListenerEnabled = true,
            deviceAdminEnabled = false,
        )

        assertContains(finding.orEmpty(), "Example app (example.spy)")
        assertContains(finding.orEmpty(), "notification access is enabled")
    }

    @Test
    fun `does not flag an ordinary Play-installed app with no review signals`() {
        val finding = InstalledAppRiskPolicy.finding(
            packageName = "example.calendar",
            appLabel = "Calendar",
            installerPackageName = "com.android.vending",
            sensitivePermissions = listOf("calendar"),
            accessibilityEnabled = false,
            notificationListenerEnabled = false,
            deviceAdminEnabled = false,
        )

        assertNull(finding)
    }

    @Test
    fun `flags an app with several granted sensitive permissions`() {
        val finding = InstalledAppRiskPolicy.finding(
            packageName = "example.app",
            appLabel = "Example",
            installerPackageName = "com.android.vending",
            sensitivePermissions = listOf("SMS", "microphone", "location"),
            accessibilityEnabled = false,
            notificationListenerEnabled = false,
            deviceAdminEnabled = false,
        )

        assertContains(finding.orEmpty(), "granted sensitive permissions: SMS, microphone, location")
    }
}

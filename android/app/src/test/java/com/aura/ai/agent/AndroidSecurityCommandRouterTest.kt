package com.aura.ai.agent

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AndroidSecurityCommandRouterTest {
    @Test
    fun routesPhoneMalwareScanToLocalRiskReview() {
        val step = AndroidSecurityCommandRouter.route("Scan my phone for malware or spyware")

        assertEquals("scan_installed_apps_for_risk_signals", step?.tool)
        assertEquals(emptyMap(), step?.args)
    }

    @Test
    fun routesNamedBlockRequestToAndroidSettingsWithoutClaimingItWasBlocked() {
        val step = AndroidSecurityCommandRouter.route("Block Spy Camera")

        assertEquals("open_app_settings_for_review", step?.tool)
        assertEquals(mapOf("app_name" to "Spy Camera"), step?.args)
        assertEquals(true, step?.verify?.contains("user decides whether to disable or uninstall it"))
    }

    @Test
    fun opensSettingsForExplicitAppInfoRequest() {
        val step = AndroidSecurityCommandRouter.route("Open app settings for Signal")

        assertEquals("open_app_settings_for_review", step?.tool)
        assertEquals(mapOf("app_name" to "Signal"), step?.args)
    }

    @Test
    fun doesNotTreatOrdinaryAppLaunchAsASecurityAction() {
        assertNull(AndroidSecurityCommandRouter.route("Open Waze"))
    }
}

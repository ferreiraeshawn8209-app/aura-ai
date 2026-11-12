package com.aura.ai.agent.tool

/** Local review signals only; a finding is never a malware verdict. */
internal object InstalledAppRiskPolicy {
    private const val PLAY_STORE_PACKAGE = "com.android.vending"

    fun finding(
        packageName: String,
        appLabel: String,
        installerPackageName: String?,
        sensitivePermissions: List<String>,
        accessibilityEnabled: Boolean,
        notificationListenerEnabled: Boolean,
        deviceAdminEnabled: Boolean,
    ): String? {
        val installedOutsidePlay = installerPackageName != PLAY_STORE_PACKAGE
        val reasons = buildList {
            if (accessibilityEnabled) add("accessibility service is enabled")
            if (notificationListenerEnabled) add("notification access is enabled")
            if (deviceAdminEnabled) add("device administrator access is enabled")
            if (sensitivePermissions.isNotEmpty()) {
                add("granted sensitive permissions: ${sensitivePermissions.distinct().joinToString()}")
            }
            if (installedOutsidePlay) {
                add("installer is ${installerPackageName ?: "unknown or outside Play Store"}")
            }
        }
        val reviewFlag = accessibilityEnabled || notificationListenerEnabled || deviceAdminEnabled ||
            (installedOutsidePlay && sensitivePermissions.isNotEmpty()) || sensitivePermissions.distinct().size >= 3
        if (!reviewFlag) return null
        return "${appLabel.ifBlank { packageName }} ($packageName): ${reasons.joinToString("; ")}"
    }
}
